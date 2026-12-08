#!/usr/bin/env bash
# Checks the certificate pins in app/src/main/res/xml/network_security_config.xml
# against what the backend serves today:
#
#   - one pinned key must be in the chain the phone would validate: the
#     certificates the server sends, and the root they lead to (looked up in
#     the system's CA bundle, as Let's Encrypt, for one, does not send it);
#   - the pins must have more than WARN_DAYS (60) left before they expire.
#
# A failure means the apps will soon refuse the backend, or stop pinning it.
# The host is never printed: it is the project's, and CI logs are public.
#
#   scripts/check-pins.sh https://<project-ref>.supabase.co
set -euo pipefail
cd "$(dirname "$0")/.."

host="${1:?usage: scripts/check-pins.sh <host or URL>}"
host="${host#*://}"
host="${host%%/*}"
config=app/src/main/res/xml/network_security_config.xml
warn_days="${WARN_DAYS:-60}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

pins="$(grep -o '<pin digest="SHA-256">[^<]*' "$config" | sed 's/.*>//')"
expiration="$(grep -o 'expiration="[0-9-]*"' "$config" | grep -o '[0-9][0-9-]*')"

# Base64 SHA-256 of a certificate's public key, as a <pin> holds it.
spki() {
    openssl x509 -pubkey -noout -in "$1" | openssl pkey -pubin -outform der | openssl dgst -sha256 -binary | openssl enc -base64
}
subject() { openssl x509 -in "$1" -noout -subject -nameopt RFC2253 | sed 's/^subject=//'; }

echo | openssl s_client -connect "$host:443" -servername "$host" -showcerts 2>/dev/null \
    | awk -v dir="$work" '/BEGIN CERTIFICATE/ { n++; inside = 1 } inside { print > (dir "/served" n ".pem") } /END CERTIFICATE/ { inside = 0; close(dir "/served" n ".pem") }'
if ! ls "$work"/served*.pem > /dev/null 2>&1; then
    echo "::error::Could not read the certificate chain from the backend"
    exit 1
fi

# The root the chain leads to, from the system's CA bundle.
top="$(ls "$work"/served*.pem | sort -V | tail -n 1)"
issuer="$(openssl x509 -in "$top" -noout -issuer -nameopt RFC2253 | sed 's/^issuer=//')"
for bundle in /etc/ssl/certs/ca-certificates.crt /etc/pki/tls/certs/ca-bundle.crt /mingw64/etc/ssl/certs/ca-bundle.crt; do
    [ -f "$bundle" ] || continue
    awk -v dir="$work" '/BEGIN CERTIFICATE/ { n++; inside = 1 } inside { print > (dir "/ca" n ".pem") } /END CERTIFICATE/ { inside = 0; close(dir "/ca" n ".pem") }' "$bundle"
    for ca in "$work"/ca*.pem; do
        if [ "$(subject "$ca" 2> /dev/null)" = "$issuer" ]; then
            cp "$ca" "$work/root.pem"
            break
        fi
    done
    break
done

matched=""
for cert in "$work"/served*.pem "$work"/root.pem; do
    [ -f "$cert" ] || continue
    key="$(spki "$cert")"
    name="$(subject "$cert")"
    case "$name" in CN=supabase.co*) name="the server's own certificate" ;; esac
    if grep -qxF "$key" <<< "$pins"; then
        echo "pinned   $key  $name"
        matched=yes
    else
        echo "         $key  $name"
    fi
done
if [ -z "$matched" ]; then
    echo "::error::No key in the backend's chain is pinned: the apps will refuse it. Pin the new authority's root in $config and ship an update."
    exit 1
fi

left=$(( ($(date -d "$expiration" +%s) - $(date +%s)) / 86400 ))
echo "The pins expire on $expiration, in $left days."
if [ "$left" -lt "$warn_days" ]; then
    echo "::error::The pins expire in $left days. Check the chain, move the date on in $config, and ship an update."
    exit 1
fi

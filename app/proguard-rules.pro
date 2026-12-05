# App-specific R8 keep rules, on top of the default optimize rules.
#
# The libraries this app uses ship their own rules (kotlinx.serialization,
# Retrofit, OkHttp, Hilt, Room, Firebase, ML Kit, CameraX), and the app itself
# uses no reflection, so nothing needs keeping here by default. Rules are added
# only for a problem actually seen in a release build, each with its reason.

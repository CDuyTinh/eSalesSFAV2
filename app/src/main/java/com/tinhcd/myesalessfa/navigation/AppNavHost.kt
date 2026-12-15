package com.tinhcd.myesalessfa.navigation

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.tinhcd.myesalessfa.core.ui.LocalNavAnimatedScope
import com.tinhcd.myesalessfa.core.ui.LocalSharedTransitionScope
import com.tinhcd.myesalessfa.core.ui.TrackJankState
import com.tinhcd.myesalessfa.domain.model.RouteStop
import com.tinhcd.myesalessfa.domain.model.SupportedMenu
import com.tinhcd.myesalessfa.domain.model.SupportedSteps
import com.tinhcd.myesalessfa.domain.model.VisitStatus
import com.tinhcd.myesalessfa.feature.account.AccountScreen
import com.tinhcd.myesalessfa.feature.auth.LoginScreen
import com.tinhcd.myesalessfa.feature.checkin.CheckInScreen
import com.tinhcd.myesalessfa.feature.customer.CustomerHubScreen
import com.tinhcd.myesalessfa.feature.dailytarget.DailyTargetScreen
import com.tinhcd.myesalessfa.feature.focus.FocusProductsScreen
import com.tinhcd.myesalessfa.feature.incall.steps.DisplayAuditScreen
import com.tinhcd.myesalessfa.feature.incall.steps.FeedbackScreen
import com.tinhcd.myesalessfa.feature.incall.steps.MarketInfoScreen
import com.tinhcd.myesalessfa.feature.incall.steps.NearExpiryScreen
import com.tinhcd.myesalessfa.feature.incall.steps.NoteStepScreen
import com.tinhcd.myesalessfa.feature.incall.steps.PosmScreen
import com.tinhcd.myesalessfa.feature.incall.steps.StockCountScreen
import com.tinhcd.myesalessfa.feature.incall.steps.SurveyScreen
import com.tinhcd.myesalessfa.feature.incall.steps.TakeOrderScreen
import com.tinhcd.myesalessfa.feature.leave.LeaveScreen
import com.tinhcd.myesalessfa.feature.newcustomer.CustomerDossierScreen
import com.tinhcd.myesalessfa.feature.newcustomer.NewCustomerScreen
import com.tinhcd.myesalessfa.feature.notification.NotificationScreen
import com.tinhcd.myesalessfa.feature.promotion.PromotionCatalogueScreen
import com.tinhcd.myesalessfa.feature.receivables.ReceivablesScreen
import com.tinhcd.myesalessfa.feature.reports.ReportsMenuScreen
import com.tinhcd.myesalessfa.feature.reports.ReportsScreen
import com.tinhcd.myesalessfa.feature.routemap.RouteMapScreen
import com.tinhcd.myesalessfa.feature.shell.MainShell
import com.tinhcd.myesalessfa.feature.sitestock.SiteStockScreen
import com.tinhcd.myesalessfa.feature.traderegis.TradeRegisScreen
import com.tinhcd.myesalessfa.feature.workday.WorkDayScreen
import com.tinhcd.myesalessfa.feature.worknote.WorkNoteScreen
import com.tinhcd.myesalessfa.feature.workplan.WorkPlanScope
import com.tinhcd.myesalessfa.feature.workplan.WorkPlanScreen
import com.tinhcd.myesalessfa.push.FollowPushRoute

/**
 * Janky frames (debug builds) name the screen they were drawn on. Its own
 * composable so that following the back stack recomposes only this, not the
 * whole graph, on every navigation.
 */
@Composable
private fun TrackScreenForJank(navController: NavHostController) {
    val entry by navController.currentBackStackEntryAsState()
    TrackJankState("Screen", entry?.destination?.route?.let(::screenName))
}

/** "Step" for "com.tinhcd.myesalessfa.navigation.Destination.Step/{visitId}/…": the type, without its arguments. */
internal fun screenName(route: String): String = route.substringBefore('/').substringBefore('?').substringAfterLast('.')

@Composable
fun AppNavHost(
    startDestination: Destination,
    navController: NavHostController = rememberNavController(),
) {
    FollowPushRoute(navController, Destination.Shell, ::pushDestination)
    TrackScreenForJank(navController)

    // One shared-transition scope around the whole graph, so an element can
    // travel from one destination to the next (the shop's picture from a route
    // card into its banner). Destinations that take part also publish their
    // own animation scope; see [sharedComposable] below.
    SharedTransitionLayout {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                // A new screen comes in from the right over the old one, which drifts
                // left and fades; back runs it in reverse. The pop pair is what the
                // predictive back gesture scrubs, so the rep sees the screen they are
                // returning to while still dragging.
                enterTransition = { slideInHorizontally(tween(NAV_MS)) { it / 4 } + fadeIn(tween(NAV_MS)) },
                exitTransition = { slideOutHorizontally(tween(NAV_MS)) { -it / 10 } + fadeOut(tween(NAV_MS)) },
                popEnterTransition = { slideInHorizontally(tween(NAV_MS)) { -it / 10 } + fadeIn(tween(NAV_MS)) },
                popExitTransition = { slideOutHorizontally(tween(NAV_MS)) { it / 4 } + fadeOut(tween(NAV_MS)) },
            ) {
                composable<Destination.Login> {
                    LoginScreen(
                        onSignedIn = {
                            navController.navigate(Destination.Shell) {
                                // No going back to the login form with the hardware
                                // button once a session exists.
                                popUpTo<Destination.Login> { inclusive = true }
                            }
                        },
                    )
                }

                sharedComposable<Destination.Shell> {
                    MainShell(
                        onOpenMap = { navController.navigate(Destination.RouteMap) },
                        onOpenAccount = { navController.navigate(Destination.Account) },
                        onOpenWorkDay = { navController.navigate(Destination.WorkDay) },
                        onOpenNotifications = { navController.navigate(Destination.Notifications) },
                        onOpenMenuEntry = { code -> menuDestination(code)?.let { navController.navigate(it) } },
                        onOpenStop = { stop -> navController.navigateToStop(stop) },
                        onOpenCustomer = { stop -> navController.navigateToCustomer(stop) },
                        // Straight to the step from the work sheet, skipping the outlet
                        // screen. The rep is already inside the visit — the shortcut
                        // exists precisely to save them the two screens back to it.
                        onOpenVisitStep = { visitId, customerId, formId ->
                            navController.navigate(Destination.Step(visitId, customerId, formId))
                        },
                        onSignedOut = {
                            navController.navigate(Destination.Login) {
                                popUpTo(0) { inclusive = true }
                            }
                        },
                    )
                }

                composable<Destination.Leave> {
                    LeaveScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.WorkNotes> {
                    WorkNoteScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.TradeRegis> {
                    TradeRegisScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.CustomerDossier> {
                    CustomerDossierScreen(
                        onBack = { navController.popBackStack() },
                        onRegisterNew = { navController.navigate(Destination.NewCustomer) },
                    )
                }

                composable<Destination.Notifications> {
                    NotificationScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.WorkPlans> {
                    WorkPlanScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.SiteStock> {
                    SiteStockScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.Promotions> {
                    PromotionCatalogueScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.FocusProducts> {
                    FocusProductsScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.DailyTarget> {
                    DailyTargetScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.Account> {
                    // No sign-out on success. Supabase keeps the session alive across a
                    // password change, and throwing the rep back to the login screen
                    // mid-route would cost them their place for no security gained.
                    AccountScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.RouteMap> {
                    RouteMapScreen(
                        // Same destination rule as the list: how far the visit has got
                        // decides whether a tap opens the check-in or the work list. It
                        // lives in one place so the two screens cannot diverge.
                        onOpenStop = { stop -> navController.navigateToStop(stop) },
                        onBack = { navController.popBackStack() },
                    )
                }

                composable<Destination.Receivables> {
                    ReceivablesScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.Reports> {
                    ReportsMenuScreen(
                        onBack = { navController.popBackStack() },
                        onOpenReport = { kind -> navController.navigate(Destination.Report(kind)) },
                    )
                }

                composable<Destination.Report> {
                    ReportsScreen(onBack = { navController.popBackStack() })
                }

                composable<Destination.NewCustomer> {
                    // Back to the shell. The outlet is already on today's route by the
                    // time this closes, and the route reloads when its tab resumes.
                    NewCustomerScreen(onDone = { navController.popBackStack() })
                }

                composable<Destination.WorkDay> {
                    // Back to the shell either way. The punch went through the repository
                    // the shell is collecting, so the bar and the drawer already know.
                    WorkDayScreen(onDone = { navController.popBackStack() })
                }

                composable<Destination.CheckIn> {
                    // Back to the route list, which reloads and now shows the stop as
                    // in progress. Going straight into the workflow would need the new
                    // visit id, which a queued check-in does not have yet.
                    CheckInScreen(onDone = { navController.popBackStack() })
                }

                sharedComposable<Destination.Customer> { entry ->
                    // The visit travels in the route rather than being looked up here:
                    // the caller already has the stop, and a second fetch could disagree
                    // with the card the rep just tapped.
                    val route = entry.toRoute<Destination.Customer>()
                    CustomerHubScreen(
                        customerId = route.customerId,
                        visitId = route.visitId,
                        onOpenStep = { formId ->
                            // Only reachable from the work tab, which only exists when
                            // there is a visit — so the id is present here.
                            navController.navigate(Destination.Step(route.visitId.orEmpty(), route.customerId, formId))
                        },
                        onCheckedOut = { navController.popBackStack<Destination.Shell>(inclusive = false) },
                        onBack = { navController.popBackStack() },
                    )
                }

                composable<Destination.Step> { entry ->
                    VisitStep(entry.toRoute(), navController)
                }
            }
        }
    }
}

/**
 * The screen for one step of a visit. The registry of what this build can
 * render lives in SupportedSteps.
 */
@Composable
private fun VisitStep(step: Destination.Step, navController: NavHostController) {
    val done: () -> Unit = { navController.popBackStack() }
    when (step.formId) {
        // The last step still served by the generic note form. Feedback used
        // to share it and outgrew it: it needs a topic and a voice note.
        SupportedSteps.OUTSIDE_CHECKING -> NoteStepScreen(onDone = done)
        SupportedSteps.FEEDBACK -> FeedbackScreen(onDone = done)
        SupportedSteps.TAKE_ORDER -> TakeOrderScreen(onDone = done)
        SupportedSteps.STOCK_OUTLET -> StockCountScreen(onDone = done)
        SupportedSteps.STOCK_OUT_DATE -> NearExpiryScreen(onDone = done)
        SupportedSteps.DISPLAY_REMARK -> DisplayAuditScreen(onDone = done)
        SupportedSteps.POSM_STATUS -> PosmScreen(onDone = done)

        // The only step that opens a list rather than a form: an outlet owes
        // every survey live for its branch today. A questionnaire on that
        // list comes back through this same route with its id named, which
        // is the `surveyTypeId != null` arm below.
        SupportedSteps.MARKET_INFO ->
            if (step.surveyTypeId == null) {
                MarketInfoScreen(
                    onDone = done,
                    onOpenQuestionnaire = { id -> navController.navigate(step.copy(surveyTypeId = id)) },
                )
            } else {
                SurveyScreen(onDone = done)
            }

        // Every questionnaire step shares this screen. Adding another is a
        // survey_type row naming its form id, plus that id in SupportedSteps —
        // no branch of its own. market_info is spoken for above: it opens a
        // list first, and reaches this screen through the arm that names a
        // questionnaire.
        in SupportedSteps.surveyFormIds -> SurveyScreen(onDone = done)

        // The step list already refuses to open these, but answering an
        // unknown step with a note form would record the wrong shape of
        // data under its name — worse than not opening at all.
        else -> LaunchedEffect(Unit) { navController.popBackStack() }
    }
}

/**
 * Where a menu entry opens. The shell has already refused anything not in
 * SupportedMenu, so an unknown code here would be a registry that disagrees
 * with itself rather than a rep pressing something odd.
 */
private fun menuDestination(code: String): Destination? = when (code) {
    // The menu opens the dossier, not the blank form: a rep reaching for
    // "khách hàng mới" is as often checking on one they filed as starting another.
    SupportedMenu.NEW_CUSTOMER -> Destination.CustomerDossier
    SupportedMenu.REPORT -> Destination.Reports
    SupportedMenu.TRADE_REGIS -> Destination.TradeRegis
    SupportedMenu.RECEIVABLE -> Destination.Receivables
    SupportedMenu.DAILY_SALES_TARGET -> Destination.DailyTarget
    SupportedMenu.SALES_FOCUS -> Destination.FocusProducts
    SupportedMenu.TRADE_PROMOTION -> Destination.Promotions
    SupportedMenu.SITE -> Destination.SiteStock
    SupportedMenu.WORKING_NOTE -> Destination.WorkNotes
    SupportedMenu.MY_TASK -> Destination.WorkPlans(WorkPlanScope.ASSIGNED)
    SupportedMenu.WORKING_PLAN -> Destination.WorkPlans(WorkPlanScope.MINE)
    SupportedMenu.LEAVE_APPLICATION -> Destination.Leave
    else -> null
}

/** Long enough to follow, short enough not to be in the way forty times a day. */
private const val NAV_MS = 300

/**
 * [composable] for a destination that has shared elements: it publishes its
 * own enter/exit animation so [sharedContainer] can follow it.
 */
private inline fun <reified T : Destination> NavGraphBuilder.sharedComposable(
    noinline content: @Composable (NavBackStackEntry) -> Unit,
) = composable<T> { entry ->
    CompositionLocalProvider(LocalNavAnimatedScope provides this) { content(entry) }
}

/**
 * The action chip on a stop: start the visit, or step back into one already open.
 *
 * How far the visit has got decides it: already checked in means the rep wants
 * the work list, not the check-in form again. Shared by the route list and the
 * map so the two cannot come to different conclusions about the same stop.
 *
 * Not the same as tapping the card, which opens the outlet's screen without
 * committing to anything — see [NavHostController.navigateToCustomer]. Keeping
 * the two apart is what lets a rep read a shop's credit limit without leaving a
 * check-in behind that says they were there.
 */
private fun NavHostController.navigateToStop(stop: RouteStop) {
    val visitId = stop.visitId
    if (stop.status == VisitStatus.IN_PROGRESS && visitId != null) {
        navigate(Destination.Customer(stop.customer.id, visitId))
    } else {
        navigate(Destination.CheckIn(stop.customer.id))
    }
}

/**
 * Tapping the card itself. Carries the visit only while one is open, so a rep
 * who is mid-visit lands on the work tab rather than on a screen that has
 * forgotten they are inside a call.
 *
 * A finished visit keeps its id, and passing that would put a work tab with a
 * live Check-out button on a stop that was closed hours ago. Same rule the
 * legacy used: the tab belongs to the call in progress, not to any call.
 */
private fun NavHostController.navigateToCustomer(stop: RouteStop) {
    val openVisit = stop.visitId.takeIf { stop.status == VisitStatus.IN_PROGRESS }
    navigate(Destination.Customer(stop.customer.id, openVisit))
}

/** Where a tapped push opens; the screen names are the ones the edge functions send. */
private fun pushDestination(screen: String): Destination? = when (screen) {
    "leave" -> Destination.Leave
    "new_customer" -> Destination.CustomerDossier
    "trade_regis" -> Destination.TradeRegis
    "work_plan" -> Destination.WorkPlans(WorkPlanScope.ASSIGNED)
    // "dashboard": the shell opens on Tổng quan already.
    else -> null
}

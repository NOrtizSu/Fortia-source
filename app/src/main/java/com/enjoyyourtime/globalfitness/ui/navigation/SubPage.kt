package com.enjoyyourtime.globalfitness.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.enjoyyourtime.globalfitness.ui.components.LocalPageMaxWidth
import com.enjoyyourtime.globalfitness.ui.components.PageMaxWidth
import com.enjoyyourtime.globalfitness.ui.components.pageContentWidth
import com.enjoyyourtime.globalfitness.ui.components.pageMargin
import com.enjoyyourtime.globalfitness.ui.theme.AppMotion

/**
 * Sub-pages slide in from the end and back out (also with the predictive back gesture; the end is
 * the left in right-to-left languages). [content]
 * gets a back action that ignores repeated taps during the exit animation, and the back stack
 * entry (for route arguments).
 *
 * On a wide window (tablet, foldable, landscape) the page's top bar spans the window and its content
 * is at most [PageMaxWidth] wide, centred: pages place it with [pageContentWidth] (a scrolling column,
 * inside the scroll so that it scrolls from the window's edges), [pageMargin] (a lazy list) or a scaffold
 * helper that does it for them (SubPage). A page whose content should use the whole width,
 * such as a camera preview (meal photo, barcode, a live scanner), passes [fullWidth] = true: those
 * helpers then leave its content as wide as the window ([LocalPageMaxWidth] is unspecified).
 */
fun NavGraphBuilder.subPageWithArgs(
    route: String,
    navController: NavHostController,
    arguments: List<NamedNavArgument> = emptyList(),
    fullWidth: Boolean = false,
    content: @Composable (back: () -> Unit, entry: NavBackStackEntry) -> Unit,
) {
    composable(
        route,
        arguments = arguments,
        enterTransition = { slideIntoContainer(SlideDirection.Start, AppMotion.spatial()) { it / 3 } + fadeIn(AppMotion.effects()) },
        exitTransition = { fadeOut(AppMotion.effects()) },
        popEnterTransition = { fadeIn(AppMotion.effects()) },
        popExitTransition = { slideOutOfContainer(SlideDirection.End, AppMotion.spatial()) { it / 3 } + fadeOut(AppMotion.effects()) },
    ) { entry ->
        // LocalLifecycleOwner is this back stack entry: a second tap after it started leaving is dropped.
        val back = dropUnlessResumed { navController.popBackStack() }
        CompositionLocalProvider(LocalPageMaxWidth provides if (fullWidth) Dp.Unspecified else PageMaxWidth) {
            content(back, entry)
        }
    }
}

/** A sub-page without arguments (see [subPageWithArgs], also for [fullWidth]). */
fun NavGraphBuilder.subPage(
    route: String,
    navController: NavHostController,
    fullWidth: Boolean = false,
    content: @Composable (back: () -> Unit) -> Unit,
) = subPageWithArgs(route, navController, fullWidth = fullWidth) { back, _ -> content(back) }

/** Opens a sub-page once, even on a double tap. */
fun NavHostController.openSubPage(route: String) {
    navigate(route) { launchSingleTop = true }
}

package com.watermark.camera.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.watermark.camera.ui.camera.CameraScreen
import com.watermark.camera.ui.collage.CollageHandoff
import com.watermark.camera.ui.collage.CollageScreen
import com.watermark.camera.ui.gallery.GalleryScreen
import com.watermark.camera.ui.gallery.GalleryPhotoMotionHost
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.motion.LocalWmInteractiveBackCommit
import com.watermark.camera.ui.design.motion.rememberWmBackMotion
import com.watermark.camera.ui.navigation.Routes
import com.watermark.camera.ui.markup.MarkupScreen
import com.watermark.camera.ui.onboarding.OnboardingScreen
import com.watermark.camera.ui.settings.AboutScreen
import com.watermark.camera.ui.settings.SettingsScreen
import com.watermark.camera.ui.guide.GuideStep
import com.watermark.camera.ui.guide.GuidedContent
import com.watermark.camera.ui.viewer.PhotoViewerScreen
import com.watermark.camera.util.UiPrefs
import com.watermark.camera.util.FirstGuideState

/**
 * 导航宿主（docs/16 §2.3）。
 *
 * 全部页面共用一个 Activity；相机页是回退栈底部，返回键从其余页面回到相机。
 * 首启未走授权说明时以 onboarding 作为起点，走完即移除出栈。
 */
@Composable
fun WatermarkApp(navController: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    val firstEntry = remember { UiPrefs.firstGuideState(context).entry }
    val startDestination = if (firstEntry == FirstGuideState.Entry.PERMISSION_INTRO) Routes.ONBOARDING else Routes.CAMERA
    var guideIndex by rememberSaveable {
        mutableIntStateOf(if (firstEntry == FirstGuideState.Entry.GUIDE) 0 else -1)
    }
    var replayGuide by rememberSaveable { mutableStateOf(false) }
    fun finishGuide() {
        if (guideIndex < 0) return
        guideIndex = -1
        UiPrefs.dismissFirstGuide(context)
        if (navController.currentDestination?.route == Routes.GALLERY) {
            navController.popBackStack(Routes.CAMERA, inclusive = false)
        }
        if (replayGuide) navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
        replayGuide = false
    }
    fun advanceGuide(step: GuideStep) {
        if (guideIndex != step.ordinal || navController.currentDestination?.route != step.route) return
        val next = step.next()
        if (next == null) finishGuide()
        else {
            guideIndex = next.ordinal
            if (next.route != step.route) navController.navigate(next.route) { launchSingleTop = true }
        }
    }

    val activity = context as? Activity
    DisposableEffect(navController, activity) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            val orientation = orientationForRoute(destination.route)
            if (activity != null && activity.requestedOrientation != orientation) {
                activity.requestedOrientation = orientation
            }
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }

    val motion = WmTheme.motion
    // Keep the CameraX surface still; only the page above it moves.
    val page = motion.medium
    val appear = if (page > 0) fadeIn(tween(page, easing = FastOutSlowInEasing)) else EnterTransition.None
    val disappear = if (page > 0) fadeOut(tween(page, easing = FastOutSlowInEasing)) else ExitTransition.None
    var gestureCommit by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(WmTheme.colors.bg)) {
        CompositionLocalProvider(LocalWmInteractiveBackCommit provides {
            gestureCommit = navController.currentBackStackEntry?.id
        }) {
            GalleryPhotoMotionHost {
                NavHost(
                    navController = navController,
                    startDestination = startDestination,
                    enterTransition = {
                        if (page <= 0 || targetState.destination.route == Routes.CAMERA) EnterTransition.None
                        else if (galleryViewerPair(initialState.destination.route, targetState.destination.route)) appear
                        else appear + slideInHorizontally(tween(page, easing = FastOutSlowInEasing)) { it * 12 / 100 }
                    },
                    exitTransition = {
                        if (page <= 0 || initialState.destination.route == Routes.CAMERA) ExitTransition.None
                        else if (galleryViewerPair(initialState.destination.route, targetState.destination.route)) disappear
                        else disappear + slideOutHorizontally(tween(page, easing = FastOutSlowInEasing)) { -it * 3 / 100 }
                    },
                    popEnterTransition = {
                        if (page <= 0 || targetState.destination.route == Routes.CAMERA) EnterTransition.None
                        else if (galleryViewerPair(initialState.destination.route, targetState.destination.route)) appear
                        else appear + slideInHorizontally(tween(page, easing = FastOutSlowInEasing)) { -it * 3 / 100 }
                    },
                    popExitTransition = {
                        if (page <= 0 || initialState.destination.route == Routes.CAMERA) ExitTransition.None
                        else if (gestureCommit == initialState.id ||
                            galleryViewerPair(initialState.destination.route, targetState.destination.route)) disappear
                        else disappear + slideOutHorizontally(tween(page, easing = FastOutSlowInEasing)) { it * 12 / 100 }
                    },
                ) {

                    composable(Routes.ONBOARDING) { entry ->
                        OnboardingScreen(
                            onDone = done@{
                                if (navController.currentBackStackEntry != entry) return@done
                                if (UiPrefs.completePermissionOnboarding(context)) guideIndex = 0
                                navController.navigate(Routes.CAMERA) {
                                    popUpTo(Routes.ONBOARDING) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable(Routes.CAMERA) {
                        val step = GuideStep.entries.getOrNull(guideIndex)?.takeIf { it.route == Routes.CAMERA }
                        GuidedContent(step, onNext = { step?.let(::advanceGuide) }, onSkip = ::finishGuide) {
                            CameraScreen(
                                onOpenGallery = { navController.navigate(Routes.GALLERY) { launchSingleTop = true } },
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                                onOpenRecent = { uri -> navController.navigate(Routes.viewer(uri)) { launchSingleTop = true } },
                            )
                        }
                    }

                    composable(Routes.GALLERY) { entry ->
                        val step = GuideStep.entries.getOrNull(guideIndex)?.takeIf { it.route == Routes.GALLERY }
                        GuidedContent(step, onNext = { step?.let(::advanceGuide) }, onSkip = ::finishGuide) {
                            GalleryScreen(
                                consumeDeletedUri = { entry.savedStateHandle.remove<String>("deletedPhotoUri") },
                                onBack = {
                                    if (navController.currentBackStackEntry == entry &&
                                        !navController.popBackStack(Routes.CAMERA, inclusive = false)
                                    ) {
                                        navController.navigate(Routes.CAMERA) {
                                            popUpTo(Routes.GALLERY) { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                onOpenViewer = { uri, filter, project ->
                                    if (navController.currentBackStackEntry == entry) {
                                        navController.navigate(Routes.viewer(uri, filter.name, project)) { launchSingleTop = true }
                                    }
                                },
                                onSendToCollage = { uris ->
                                    CollageHandoff.put(uris)
                                    navController.navigate(Routes.COLLAGE)
                                },
                            )
                        }
                    }

                    composable(
                        route = Routes.VIEWER,
                        arguments = listOf(
                            navArgument(Routes.ARG_URI) { type = NavType.StringType },
                            navArgument(Routes.ARG_FILTER) { type = NavType.StringType; nullable = true; defaultValue = null },
                            navArgument(Routes.ARG_PROJECT) { type = NavType.StringType; nullable = true; defaultValue = null },
                        ),
                    ) {
                        PhotoViewerScreen(
                            onBack = { navController.popBackStack() },
                            onOpenMarkup = { uri -> navController.navigate(Routes.markup(uri)) },
                            onDeleted = { deletedUri ->
                                navController.previousBackStackEntry?.takeIf { it.destination.route == Routes.GALLERY }
                                    ?.savedStateHandle?.set("deletedPhotoUri", deletedUri)
                                navController.popBackStack()
                            },
                        )
                    }

                    composable(
                        route = Routes.MARKUP,
                        arguments = listOf(navArgument(Routes.ARG_URI) { type = NavType.StringType }),
                    ) {
                        MarkupScreen(
                            onBack = { navController.popBackStack() },
                            onOpenSaved = { uri ->
                                navController.navigate(Routes.viewer(uri)) {
                                    popUpTo(Routes.MARKUP) { inclusive = true }
                                }
                            },
                        )
                    }

                    composable(Routes.COLLAGE) {
                        CollageScreen(
                            onBack = { navController.popBackStack() },
                            onOpenResult = { uri -> navController.navigate(Routes.viewer(uri)) },
                        )
                    }

                    composable(Routes.SETTINGS) {
                        val back = { navController.popBackStack(); Unit }
                        val backMotion = rememberWmBackMotion(onBack = back)
                        Box(Modifier.fillMaxSize().then(backMotion)) {
                            SettingsScreen(
                                onBack = back,
                                onOpenAbout = { navController.navigate(Routes.ABOUT) },
                                onOpenGuide = {
                                    replayGuide = true
                                    guideIndex = 0
                                    if (!navController.popBackStack(Routes.CAMERA, inclusive = false)) {
                                        navController.navigate(Routes.CAMERA) { launchSingleTop = true }
                                    }
                                },
                            )
                        }
                    }

                    composable(Routes.ABOUT) {
                        val back = { navController.popBackStack(); Unit }
                        val backMotion = rememberWmBackMotion(onBack = back)
                        Box(Modifier.fillMaxSize().then(backMotion)) { AboutScreen(onBack = back) }
                    }
                }
            }
        }
    }
}


internal fun orientationForRoute(route: String?): Int = when (route) {
    Routes.GALLERY, Routes.VIEWER, Routes.COLLAGE, Routes.MARKUP -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
}

private fun galleryViewerPair(from: String?, to: String?): Boolean =
    (from == Routes.GALLERY && to == Routes.VIEWER) || (from == Routes.VIEWER && to == Routes.GALLERY)

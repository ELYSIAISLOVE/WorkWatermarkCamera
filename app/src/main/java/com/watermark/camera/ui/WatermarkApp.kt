package com.watermark.camera.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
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
import com.watermark.camera.ui.navigation.Routes
import com.watermark.camera.ui.onboarding.OnboardingScreen
import com.watermark.camera.ui.settings.AboutScreen
import com.watermark.camera.ui.settings.SettingsScreen
import com.watermark.camera.ui.viewer.PhotoViewerScreen
import com.watermark.camera.util.UiPrefs

/**
 * 导航宿主（docs/16 §2.3）。
 *
 * 全部页面共用一个 Activity；相机页是回退栈底部，返回键从其余页面回到相机。
 * 首启未走授权说明时以 onboarding 作为起点，走完即移除出栈。
 */
@Composable
fun WatermarkApp(navController: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    val startDestination = remember {
        if (UiPrefs.onboardingSeen(context)) Routes.CAMERA else Routes.ONBOARDING
    }

    NavHost(navController = navController, startDestination = startDestination) {

        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                onDone = {
                    UiPrefs.setOnboardingSeen(context, true)
                    navController.navigate(Routes.CAMERA) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                }
            )
        }

        composable(Routes.CAMERA) {
            CameraScreen(
                onOpenGallery = { navController.navigate(Routes.GALLERY) { launchSingleTop = true } },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
            )
        }

        composable(Routes.GALLERY) { entry ->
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
                onOpenViewer = { uri -> navController.navigate(Routes.viewer(uri)) },
                onSendToCollage = { uris ->
                    CollageHandoff.put(uris)
                    navController.navigate(Routes.COLLAGE)
                },
            )
        }

        composable(
            route = Routes.VIEWER,
            arguments = listOf(navArgument(Routes.ARG_URI) { type = NavType.StringType }),
        ) { viewer ->
            PhotoViewerScreen(
                onBack = { navController.popBackStack() },
                onDeleted = {
                    navController.previousBackStackEntry?.takeIf { it.destination.route == Routes.GALLERY }
                        ?.savedStateHandle?.set("deletedPhotoUri", viewer.arguments?.getString(Routes.ARG_URI))
                    navController.popBackStack()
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
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenAbout = { navController.navigate(Routes.ABOUT) },
            )
        }

        composable(Routes.ABOUT) {
            AboutScreen(onBack = { navController.popBackStack() })
        }
    }
}

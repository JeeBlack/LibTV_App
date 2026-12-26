package com.libreplay.app

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.libreplay.app.ui.components.FloatingBottomNav
import com.libreplay.app.ui.components.ToastOverlay
import com.libreplay.app.ui.screens.DetailPlayerScreen
import com.libreplay.app.ui.screens.HomeScreen
import com.libreplay.app.ui.screens.SearchScreen
import com.libreplay.app.ui.screens.SourceHubScreen
import com.libreplay.app.ui.theme.LibrePlayTheme
import com.libreplay.app.ui.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    private val isInPipModeState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            LibrePlayTheme {
                LibrePlayApp(
                    isInPipMode = isInPipModeState.value,
                    onEnterPip = { enterPipIfSupported() }
                )
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState.value = isInPictureInPictureMode
    }

    private fun enterPipIfSupported(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }.getOrDefault(false)
    }
}

@Composable
private fun LibrePlayApp(
    isInPipMode: Boolean,
    onEnterPip: () -> Boolean,
    vm: MainViewModel = viewModel()
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val toastMessage by vm.toastMessage.collectAsState()

    val showBottomBar = !isInPipMode && (route == "home" || route == "source_hub")

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(navController = navController, startDestination = "home") {
            composable("home") {
                HomeScreen(
                    viewModel = vm,
                    onOpenSearch = { navController.navigate("search") },
                    onOpenDetail = { vod ->
                        vm.primeDetail(vod)
                        val s = Uri.encode(vod.sourceId)
                        val v = Uri.encode(vod.vodId)
                        navController.navigate("detail/$s/$v")
                    }
                )
            }
            composable("search") {
                SearchScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenDetail = { vod ->
                        vm.primeDetail(vod)
                        val s = Uri.encode(vod.sourceId)
                        val v = Uri.encode(vod.vodId)
                        navController.navigate("detail/$s/$v")
                    }
                )
            }
            composable("source_hub") {
                SourceHubScreen(
                    viewModel = vm,
                    onOpenDetail = { sourceId, vodId ->
                        navController.navigate("detail/${Uri.encode(sourceId)}/${Uri.encode(vodId)}")
                    }
                )
            }
            composable(
                route = "detail/{sourceId}/{vodId}",
                arguments = listOf(
                    navArgument("sourceId") { type = NavType.StringType },
                    navArgument("vodId") { type = NavType.StringType }
                )
            ) { entry ->
                val sId = Uri.decode(entry.arguments?.getString("sourceId").orEmpty())
                val vId = Uri.decode(entry.arguments?.getString("vodId").orEmpty())
                DetailPlayerScreen(
                    viewModel = vm,
                    sourceId = sId,
                    vodId = vId,
                    isInPipMode = isInPipMode,
                    onEnterPip = {
                        if (!onEnterPip()) {
                            vm.showToast("当前设备暂不支持画中画模式")
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }

        if (showBottomBar) {
            FloatingBottomNav(
                activeRoute = route,
                onNavigate = { target ->
                    when (target) {
                        "search" -> navController.navigate("search") { launchSingleTop = true }
                        "home" -> navController.navigate("home") {
                            popUpTo("home") { inclusive = false }
                            launchSingleTop = true
                        }
                        "source_hub" -> navController.navigate("source_hub") {
                            popUpTo("home") { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        if (!isInPipMode) {
            ToastOverlay(
                message = toastMessage,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (showBottomBar) 82.dp else 28.dp)
            )
        }
    }
}

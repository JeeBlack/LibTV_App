package com.libreplay.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.libreplay.app.ui.screens.DetailPlayerScreen
import com.libreplay.app.ui.screens.HomeScreen
import com.libreplay.app.ui.screens.SearchScreen
import com.libreplay.app.ui.screens.SourceHubScreen
import com.libreplay.app.ui.theme.CardSurfaceDark
import com.libreplay.app.ui.theme.ElectricViolet
import com.libreplay.app.ui.theme.LibrePlayTheme
import com.libreplay.app.ui.theme.TextMuted
import com.libreplay.app.ui.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LibrePlayTheme {
                LibrePlayApp()
            }
        }
    }
}

@Composable
private fun LibrePlayApp(vm: MainViewModel = viewModel()) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    val showBottomBar = route == "home" || route == "source_hub"

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = CardSurfaceDark) {
                    NavigationBarItem(
                        selected = route == "home",
                        onClick = {
                            navController.navigate("home") {
                                popUpTo("home") { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Rounded.Home, contentDescription = "探索") },
                        label = { Text("探索") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = ElectricViolet,
                            selectedTextColor = ElectricViolet,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted
                        )
                    )
                    NavigationBarItem(
                        selected = route == "source_hub",
                        onClick = {
                            navController.navigate("source_hub") {
                                popUpTo("home") { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Rounded.Person, contentDescription = "我的") },
                        label = { Text("我的") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = ElectricViolet,
                            selectedTextColor = ElectricViolet,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (showBottomBar) padding.calculateBottomPadding() else 0.dp)
        ) {
            NavHost(navController = navController, startDestination = "home") {
                composable("home") {
                    HomeScreen(
                        viewModel = vm,
                        onOpenSearch = { navController.navigate("search") },
                        onOpenDetail = { vod ->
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
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}

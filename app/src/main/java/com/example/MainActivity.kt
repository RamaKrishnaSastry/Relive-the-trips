package com.example

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TempleHindu
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.auth.AuthRepository
import com.example.auth.AuthState
import com.example.auth.AuthViewModel
import com.example.data.db.TempleMapDatabase
import com.example.data.network.ConnectivityObserver
import com.example.data.places.SearchRepository
import com.example.data.repository.TempleRepository
import com.example.sync.DriveSyncManager
import com.example.ui.auth.AuthScreen
import com.example.ui.home.AuthenticatedHomeScreen
import com.example.ui.theme.TravelTempleTheme
import com.example.ui.viewmodel.TempleViewModel
import com.example.ui.viewmodel.ThemeMode

class MainActivity : ComponentActivity() {

    private val authRepository by lazy { AuthRepository(applicationContext) }
    private val authViewModel: AuthViewModel by viewModels {
        AuthViewModel.Factory(authRepository)
    }

    private val templeDatabase by lazy {
        TempleMapDatabase.getDatabase(applicationContext, lifecycleScope)
    }

    private val templeRepository by lazy {
        TempleRepository(
            placeDao = templeDatabase.placeDao(),
            categoryDao = templeDatabase.categoryDao(),
            tripDao = templeDatabase.tripDao(),
            visitDao = templeDatabase.visitDao(),
            mediaLinkDao = templeDatabase.mediaLinkDao(),
            database = templeDatabase
        )
    }

    private val driveSyncManager by lazy {
        DriveSyncManager(applicationContext, templeRepository)
    }

    private val connectivityObserver by lazy {
        ConnectivityObserver(applicationContext)
    }

    private val searchRepository by lazy {
        SearchRepository(applicationContext, templeRepository)
    }

    private val templeViewModel: TempleViewModel by viewModels {
        TempleViewModel.Factory(
            applicationContext,
            templeRepository,
            driveSyncManager,
            connectivityObserver,
            searchRepository
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val themeMode by templeViewModel.themeMode.collectAsStateWithLifecycle()
            val isDark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            val authState by authViewModel.authState.collectAsStateWithLifecycle()
            val isSigningIn by authViewModel.isSigningIn.collectAsStateWithLifecycle()
            val errorMessage by authViewModel.errorMessage.collectAsStateWithLifecycle()

            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val window = (view.context as Activity).window
                    val lightSystemBars = !isDark && authState is AuthState.Authenticated
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = lightSystemBars
                        isAppearanceLightNavigationBars = !isDark && authState !is AuthState.Unauthenticated && authState !is AuthState.Error
                    }
                }
            }

            TravelTempleTheme(darkTheme = isDark) {
                Crossfade(targetState = authState, label = "AuthCrossfade") { state ->
                    when (state) {
                        is AuthState.Loading -> {
                            LoadingSplashScreen()
                        }
                        is AuthState.Unauthenticated -> {
                            AuthScreen(
                                viewModel = authViewModel,
                                isSigningIn = isSigningIn,
                                errorMessage = errorMessage
                            )
                        }
                        is AuthState.Authenticated -> {
                            LaunchedEffect(state.user.id) {
                                templeViewModel.setOwnerId(state.user.id)
                                templeViewModel.syncWithDriveOnLaunch(state.user.email)
                            }

                            key(state.user.id) {
                                AuthenticatedHomeScreen(
                                    user = state.user,
                                    templeViewModel = templeViewModel,
                                    onUpdateUser = { name, email, photo -> authViewModel.updateUserProfile(name, email, photo) },
                                    onSignOut = { authViewModel.signOut(this@MainActivity) }
                                )
                            }
                        }
                        is AuthState.Error -> {
                            AuthScreen(
                                viewModel = authViewModel,
                                isSigningIn = isSigningIn,
                                errorMessage = state.message
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LoadingSplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.TempleHindu,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(20.dp))
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

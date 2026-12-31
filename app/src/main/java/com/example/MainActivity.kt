package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.DeliveryDining
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.DeliveryDining
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.notifications.OfferAlertManager
import com.example.ui.AuthState
import com.example.ui.CourierViewModel
import com.example.ui.components.ForegroundOfferAlertBanner
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.SubstitutionScreen
import com.example.ui.screens.TripsScreen
import com.example.ui.screens.WalletScreen
import com.example.ui.theme.TapLinkTheme

private enum class MainTab(
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
) {
  TRIPS(R.string.nav_trips, Icons.Rounded.DeliveryDining, Icons.Outlined.DeliveryDining, "tab_trips"),
  WALLET(R.string.nav_wallet, Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "tab_wallet"),
  ACCOUNT(R.string.nav_account, Icons.Rounded.Person, Icons.Outlined.Person, "tab_account"),
}

class MainActivity : ComponentActivity() {
  private val viewModel: CourierViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    handleOfferIntent(intent)

    setContent {
      TapLinkTheme {
        TapLinkApp(viewModel = viewModel)
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleOfferIntent(intent)
  }

  override fun onResume() {
    super.onResume()
    viewModel.onAppForegroundChanged(true)
  }

  override fun onStop() {
    super.onStop()
    viewModel.onAppForegroundChanged(false)
  }

  private fun handleOfferIntent(intent: Intent?) {
    if (intent == null) return
    val offerId = intent.getIntExtra(OfferAlertManager.EXTRA_OFFER_ID, -1)
    if (offerId > 0) {
      viewModel.handleOfferNotificationTap(offerId, intent.getLongExtra(OfferAlertManager.EXTRA_EVENT_ID, 0L))
      intent.removeExtra(OfferAlertManager.EXTRA_OFFER_ID)
    } else if (intent.getBooleanExtra(OfferAlertManager.EXTRA_OPEN_TRIPS, false)) {
      OfferAlertManager.dismissActiveAlert(intent.getLongExtra(OfferAlertManager.EXTRA_EVENT_ID, 0L))
    }
    intent.removeExtra(OfferAlertManager.EXTRA_OPEN_TRIPS)
    intent.removeExtra(OfferAlertManager.EXTRA_EVENT_ID)
  }
}

@Composable
private fun TapLinkApp(viewModel: CourierViewModel) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  var activeTab by rememberSaveable { mutableStateOf(MainTab.TRIPS) }
  var showDiagnostics by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(uiState.snackMessage) {
    val msg = uiState.snackMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      viewModel.consumeSnackMessage()
    }
  }

  LaunchedEffect(uiState.navigateToTripsSignal) {
    if (uiState.navigateToTripsSignal > 0) {
      showDiagnostics = false
      activeTab = MainTab.TRIPS
    }
  }

  when (val auth = uiState.authState) {
    AuthState.Checking -> {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
      ) {
        CircularProgressIndicator()
      }
    }

    AuthState.Unauthenticated -> {
      LoginScreen(
        apiBaseUrl = uiState.apiBaseUrl,
        isLoading = uiState.loginLoading,
        errorMessage = uiState.loginError,
        emailError = uiState.loginEmailError,
        passwordError = uiState.loginPasswordError,
        logoutRevocationPending = uiState.logoutRevocationPending,
        onLogin = viewModel::login,
        onSaveServer = viewModel::updateServerDomain,
      )
    }

    is AuthState.Authenticated -> {
      val trip = uiState.trips.viajeActivo
      val tripScroll = rememberSaveable(trip?.id, trip?.nextPendingStep?.id, saver = LazyListState.Saver) {
        LazyListState()
      }
      uiState.trips.substitution?.let { session ->
        SubstitutionScreen(
          state = session,
          onEdit = viewModel::editSubstitutions,
          onQuote = viewModel::quoteSubstitutions,
          onConfirm = viewModel::confirmSubstitutions,
          onRetry = viewModel::retrySubstitutions,
          onClose = viewModel::closeSubstitutions,
        )
        return
      }
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
          containerColor = MaterialTheme.colorScheme.background,
          contentWindowInsets = WindowInsets.safeDrawing,
          snackbarHost = { SnackbarHost(snackbarHostState) },
          bottomBar = {
            if (!useRail && !showDiagnostics) {
              NavigationBar(windowInsets = WindowInsets.navigationBars) {
                MainTab.entries.forEach { tab ->
                  val selected = activeTab == tab
                  NavigationBarItem(
                    selected = selected,
                    onClick = {
                      activeTab = tab
                      if (tab == MainTab.WALLET && uiState.wallet.data == null) {
                        viewModel.loadWallet()
                      }
                    },
                    icon = {
                      Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = stringResource(tab.labelRes),
                      )
                    },
                    label = { Text(stringResource(tab.labelRes)) },
                    modifier = Modifier.testTag(tab.testTag),
                  )
                }
              }
            }
          },
        ) { innerPadding ->
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(innerPadding),
          ) {
            Row(modifier = Modifier.fillMaxSize()) {
              if (useRail && !showDiagnostics) {
                NavigationRail {
                  MainTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    NavigationRailItem(
                      selected = selected,
                      onClick = {
                        activeTab = tab
                        if (tab == MainTab.WALLET && uiState.wallet.data == null) {
                          viewModel.loadWallet()
                        }
                      },
                      icon = {
                        Icon(
                          imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                          contentDescription = stringResource(tab.labelRes),
                        )
                      },
                      label = { Text(stringResource(tab.labelRes)) },
                      modifier = Modifier.testTag(tab.testTag),
                    )
                  }
                }
              }

              Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                if (showDiagnostics) {
                  DiagnosticsScreen(
                    diagnostics = uiState.diagnostics,
                    telemetry = uiState.telemetry,
                    overlayEnabled = uiState.overlayEnabled,
                    alertSoundEnabled = uiState.alertSoundEnabled,
                    alertVibrationEnabled = uiState.alertVibrationEnabled,
                    onBack = { showDiagnostics = false },
                    onRefreshDiagnostics = viewModel::refreshDiagnostics,
                    onLocationPermissionGranted = viewModel::onLocationPermissionGranted,
                    onOverlayToggle = viewModel::setOverlayEnabled,
                    onAlertSoundToggle = viewModel::setAlertSoundEnabled,
                    onAlertVibrationToggle = viewModel::setAlertVibrationEnabled,
                    onTestLocalAlert = viewModel::triggerLocalTestAlert,
                  )
                } else {
                  when (activeTab) {
                    MainTab.TRIPS -> TripsScreen(
                      tripScroll = tripScroll,
                      courierName = auth.repartidor.name,
                      connectionStatus = uiState.connectionStatus,
                      isTogglingConnection = uiState.isTogglingConnection,
                      tripsState = uiState.trips,
                      onOpenDiagnostics = {
                        viewModel.refreshDiagnostics()
                        showDiagnostics = true
                      },
                      onToggleConnection = viewModel::toggleConnection,
                      onRefresh = { viewModel.loadTrips(manualDispatchReview = true) },
                      onAcceptOffer = viewModel::acceptOffer,
                      onToggleOrder = viewModel::toggleOrder,
                      onSubstitute = viewModel::openSubstitutions,
                      onConfirmEarlier = viewModel::confirmEarlierPickups,
                      onConfirmStep = viewModel::confirmCurrentStep,
                      onRetryPending = viewModel::retryPendingConfirmation,
                      onToggleShareLocation = viewModel::toggleShareDeliveryLocation,
                      onDismissNotice = viewModel::clearTripNotice,
                    )

                    MainTab.WALLET -> WalletScreen(
                      walletState = uiState.wallet,
                      onLoadWallet = { desde, hasta -> viewModel.loadWallet(desde, hasta) },
                      onRequestWithdrawal = viewModel::requestWithdrawal,
                      onDiscardPending = viewModel::discardPendingWithdrawal,
                      onClearFeedback = viewModel::clearWalletFeedback,
                    )

                    MainTab.ACCOUNT -> AccountScreen(
                      auth = auth,
                      connectionStatus = uiState.connectionStatus,
                      isTogglingConnection = uiState.isTogglingConnection,
                      fcmBusy = uiState.fcmBusy,
                      apiBaseUrl = uiState.apiBaseUrl,
                      onToggleConnection = viewModel::toggleConnection,
                      onRefreshFcm = viewModel::registerOrRefreshFcm,
                      onRemoveFcm = viewModel::removeFcmRegistration,
                      onOpenDiagnostics = {
                        viewModel.refreshDiagnostics()
                        showDiagnostics = true
                      },
                      onSaveServer = viewModel::updateServerDomain,
                      onLogout = viewModel::logout,
                    )
                  }
                }
              }
            }

            // Alerta de oferta en primer plano con Ver oferta y Silenciar
            ForegroundOfferAlertBanner(
              alert = uiState.activeAlert,
              onViewOffer = { viajeId ->
                if (viajeId > 0) {
                  showDiagnostics = false
                  activeTab = MainTab.TRIPS
                  viewModel.handleOfferNotificationTap(viajeId)
                } else {
                  viewModel.dismissAlert()
                }
              },
              onSilence = viewModel::silenceAlert,
              onDismiss = viewModel::dismissAlert,
              modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
            )
          }
        }
      }
    }
  }
}

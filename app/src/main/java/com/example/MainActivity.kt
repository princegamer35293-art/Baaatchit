package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.auth.AuthScreen
import com.example.ui.TutorViewModel
import com.example.ui.screens.PhrasebookScreen
import com.example.ui.screens.TalkScreen
import com.example.ui.theme.RoboTutorTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

const val ROUTE_TALK = "talk"
const val ROUTE_PHRASEBOOK = "phrasebook"

private data class NavDestinationItem(
  val route: String,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

private val NAV_ITEMS =
  listOf(
    NavDestinationItem(
      route = ROUTE_TALK,
      labelRes = R.string.nav_talk,
      selectedIcon = Icons.Filled.RecordVoiceOver,
      unselectedIcon = Icons.Outlined.RecordVoiceOver,
      testTag = "nav_talk",
    ),
    NavDestinationItem(
      route = ROUTE_PHRASEBOOK,
      labelRes = R.string.nav_saved,
      selectedIcon = Icons.Filled.Bookmark,
      unselectedIcon = Icons.Outlined.BookmarkBorder,
      testTag = "nav_saved",
    ),
  )

class MainActivity : ComponentActivity() {
  private var containerInitialized = false
  private val container by lazy {
    containerInitialized = true
    RoboTutorContainer(applicationContext)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
    configureAppCheck(this, intent)

    enableEdgeToEdge()

    setContent {
      RoboTutorTheme {
        AppContent(container = container)
      }
    }
  }

  override fun onDestroy() {
    if (isFinishing && containerInitialized) {
      container.voiceEngine.release()
    }
    super.onDestroy()
  }
}

@Composable
fun AppContent(container: RoboTutorContainer) {
  val context = LocalContext.current
  val firebaseReady = remember(context) {
    FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
  }
  if (!firebaseReady) {
    AuthScreen(onAuthSuccess = {}, firebaseConfigured = false)
    return
  }

  var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

  DisposableEffect(Unit) {
    val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
    Firebase.auth.addAuthStateListener(listener)
    onDispose { Firebase.auth.removeAuthStateListener(listener) }
  }

  val user = currentUser
  if (user == null) {
    AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
  } else {
    val uid = user.uid
    val displayName = user.displayName.orEmpty()
    key(uid) {
      val tutorViewModel: TutorViewModel =
        viewModel(
          key = uid,
          factory =
            TutorViewModel.factory(
              repository = container.repository,
              geminiService = container.geminiTutorService,
              aiSpeechService = container.aiSpeechService,
              voiceEngine = container.voiceEngine,
              currentUserId = uid,
              currentDisplayName = displayName,
            ),
        )
      RoboTutorAppShell(viewModel = tutorViewModel)
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoboTutorAppShell(viewModel: TutorViewModel) {
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = navBackStackEntry?.destination

  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val savedPhrasesState by viewModel.savedPhrasesState.collectAsStateWithLifecycle()
  val chatHistoryState by viewModel.chatHistoryState.collectAsStateWithLifecycle()
  val isImeVisible = WindowInsets.isImeVisible

  fun navigateTo(route: String) {
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp
    val glowPrimary = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f)
    val glowSecondary = MaterialTheme.colorScheme.secondary.copy(alpha = 0.07f)

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      containerColor = MaterialTheme.colorScheme.background,
      bottomBar = {
        if (!useRail && !isImeVisible) {
          NavigationBar(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
          ) {
            NAV_ITEMS.forEach { item ->
              val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
              NavigationBarItem(
                selected = selected,
                onClick = { navigateTo(item.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = stringResource(item.labelRes),
                  )
                },
                label = { Text(stringResource(item.labelRes)) },
                modifier = Modifier.testTag(item.testTag),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier =
          Modifier.fillMaxSize()
            .drawBehind {
              drawCircle(
                brush =
                  Brush.radialGradient(
                    colors = listOf(glowPrimary, Color.Transparent),
                    center = Offset(size.width * 0.22f, size.height * 0.14f),
                    radius = size.maxDimension * 0.52f,
                  ),
                radius = size.maxDimension * 0.52f,
                center = Offset(size.width * 0.22f, size.height * 0.14f),
              )
              drawCircle(
                brush =
                  Brush.radialGradient(
                    colors = listOf(glowSecondary, Color.Transparent),
                    center = Offset(size.width * 0.84f, size.height * 0.72f),
                    radius = size.maxDimension * 0.48f,
                  ),
                radius = size.maxDimension * 0.48f,
                center = Offset(size.width * 0.84f, size.height * 0.72f),
              )
            }
            .padding(innerPadding),
      ) {
        if (useRail) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
          ) {
            NAV_ITEMS.forEach { item ->
              val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
              NavigationRailItem(
                selected = selected,
                onClick = { navigateTo(item.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = stringResource(item.labelRes),
                  )
                },
                label = { Text(stringResource(item.labelRes)) },
                modifier = Modifier.testTag(item.testTag),
              )
            }
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
          NavHost(navController = navController, startDestination = ROUTE_TALK) {
            composable(ROUTE_TALK) {
              TalkScreen(uiState = uiState, viewModel = viewModel, isImeVisible = isImeVisible)
            }
            composable(ROUTE_PHRASEBOOK) {
              PhrasebookScreen(
                savedPhrasesState = savedPhrasesState,
                chatHistoryState = chatHistoryState,
                onSpeakWord = viewModel::speakWord,
                onDeletePhrase = viewModel::deleteSavedPhrase,
                onClearHistory = viewModel::clearHistory,
                tutorName = uiState.preferences.voicePersona.tutorName,
              )
            }
          }
        }
      }
    }
  }
}

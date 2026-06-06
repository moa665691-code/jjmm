package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.StorageScanner
import com.example.data.StorageStatistics
import com.example.data.model.FileItem
import com.example.ui.ChatMessage
import com.example.ui.MainViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

// Reusable Spring Touch Tap Modifier
fun Modifier.bounceClick(onClick: () -> Unit = {}): Modifier = composed {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "bounceScale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(isPressed) {
            detectTapGestures(
                onPress = {
                    isPressed = true
                    tryAwaitRelease()
                    isPressed = false
                },
                onTap = { onClick() }
            )
        }
}

@Composable
fun MainAppScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hasPermission by viewModel.hasStoragePermission.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val stats by viewModel.stats.collectAsState()

    // Screen State Tracker: 0 = Gallery (Home), 1 = AI Chat, 2 = Search
    var selectedTab by remember { mutableIntStateOf(0) }

    // Floating query state for Search Bar tap -> transition
    var activeSearchKeyword by remember { mutableStateOf("") }

    // Initialize scan if permission is detected as already granted when starting
    LaunchedEffect(hasPermission) {
        if (hasPermission && stats == null) {
            viewModel.triggerScan(context)
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBg),
        bottomBar = {
            if (stats != null) {
                BottomNavigationBar(
                    selectedTab = selectedTab,
                    onTabSelected = { selectedTab = it }
                )
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(DarkBg)
        ) {
            if (stats == null) {
                // If storage statistics are not generated yet, show Permissions onboarding
                PermissionRequestScreen(
                    isScanning = isScanning,
                    onGrantRealPermission = { granted ->
                        viewModel.setPermissionGranted(context, granted)
                    },
                    onTriggerDemo = {
                        viewModel.setPermissionGranted(context, false)
                    }
                )
            } else {
                // Main Application View Tabs switcher with crossfade transition
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(220)) togetherWith
                        fadeOut(animationSpec = tween(180))
                    },
                    label = "TabSwitcher"
                ) { targetTab ->
                    when (targetTab) {
                        0 -> HomeScreenContent(
                            viewModel = viewModel,
                            stats = stats!!,
                            isScanning = isScanning,
                            onRefreshTriggered = {
                                viewModel.triggerScan(context)
                            }
                        )
                        1 -> SearchScreenContent(
                            stats = stats!!,
                            onFileClicked = { file ->
                                Toast.makeText(context, "${file.name} - ${file.sizeFormatted}", Toast.LENGTH_SHORT).show()
                            },
                            onAIQueryTriggered = { query ->
                                viewModel.sendChatMessage(query)
                                selectedTab = 0
                            }
                        )
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// 1. Permission Request & Onboarding Screen
// -------------------------------------------------------------
@Composable
fun PermissionRequestScreen(
    isScanning: Boolean,
    onGrantRealPermission: (Boolean) -> Unit,
    onTriggerDemo: () -> Unit
) {
    val context = LocalContext.current
    
    // System Permission Launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val videosGranted = permissions[Manifest.permission.READ_MEDIA_VIDEO] ?: false
        val imagesGranted = permissions[Manifest.permission.READ_MEDIA_IMAGES] ?: false
        val legacyGranted = permissions[Manifest.permission.READ_EXTERNAL_STORAGE] ?: false
        
        val isGranted = videosGranted || imagesGranted || legacyGranted
        if (isGranted) {
            onGrantRealPermission(true)
            Toast.makeText(context, "Access Granted! Scanning your space...", Toast.LENGTH_SHORT).show()
        } else {
            // Graceful fallback notice, go into simulated dashboard
            onGrantRealPermission(false)
            Toast.makeText(context, "Running in Simulated Space Mode.", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Decorative glowing background circle behind Claw logo
        Box(
            modifier = Modifier
                .size(140.dp)
                .drawBehind {
                    drawCircle(
                        Brush.radialGradient(
                            colors = listOf(CyberGreenMuted, Color.Transparent),
                            center = Offset(size.width / 2, size.height / 2),
                            radius = size.width / 1.4f
                        )
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .size(84.dp)
                    .shadow(12.dp, CircleShape, spotColor = CyberGreen),
                shape = CircleShape,
                color = SurfaceDark,
                border = BorderStroke(2.dp, CyberGreen)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = "ClawFiles Logo",
                        tint = CyberGreen,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text = "ClawFiles.",
            style = MaterialTheme.typography.headlineLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.SansSerif,
                letterSpacing = (-1).sp
            ),
            color = TextPrimary
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Your storage understands itself.",
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.2.sp
            ),
            color = CyberTeal,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "To locate oversized video archives, duplicate downloads, and screenshots that waste disk space, ClawFiles requires permission to browse your media files.",
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
            color = TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(48.dp))

        if (isScanning) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    color = CyberGreen,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Indexing file architecture...",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = CyberGreen
                )
            }
        } else {
            // Action button - Real permission
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_MEDIA_IMAGES,
                                Manifest.permission.READ_MEDIA_VIDEO,
                                Manifest.permission.READ_MEDIA_AUDIO
                            )
                        )
                    } else {
                        permissionLauncher.launch(
                            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyberGreen,
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .bounceClick()
                    .testTag("grant_permission_button")
            ) {
                Text(
                    text = "Grant Dynamic Access",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Action button - Fallback Simulated Demo
            OutlinedButton(
                onClick = onTriggerDemo,
                border = BorderStroke(1.dp, TextMuted),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .bounceClick()
                    .testTag("explore_demo_button")
            ) {
                Text(
                    text = "Explore Simulated Demo",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = TextSecondary
                )
            }
        }
    }
}

// -------------------------------------------------------------
// 2. ChatGPT-Style Unified Home & AI Search Layout
// -------------------------------------------------------------
@Composable
fun TopImageShowcaseAnimation(
    stats: StorageStatistics,
    modifier: Modifier = Modifier
) {
    var currentPage by remember { mutableIntStateOf(0) }
    
    LaunchedEffect(Unit) {
        while (true) {
            delay(3500)
            currentPage = (currentPage + 1) % 3
        }
    }
    
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .shadow(12.dp, RoundedCornerShape(24.dp), spotColor = CyberTeal.copy(alpha = 0.3f))
            .background(SurfaceDark, RoundedCornerShape(24.dp))
            .border(
                1.dp,
                Brush.linearGradient(
                    colors = when (currentPage) {
                        0 -> listOf(CyberPink.copy(alpha = 0.8f), Color.Transparent)
                        1 -> listOf(CyberGreen.copy(alpha = 0.8f), Color.Transparent)
                        else -> listOf(CyberTeal.copy(alpha = 0.8f), Color.Transparent)
                    }
                ),
                RoundedCornerShape(24.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = currentPage,
            transitionSpec = {
                (fadeIn(animationSpec = tween(600, easing = EaseInOut)) + scaleIn(initialScale = 0.95f, animationSpec = tween(600))) togetherWith
                (fadeOut(animationSpec = tween(500, easing = EaseInOut)) + scaleOut(targetScale = 1.05f, animationSpec = tween(500)))
            },
            label = "showcaseSlide"
        ) { page ->
            when (page) {
                0 -> ShowcaseSlideItem(
                    title = "Media & Screenshots",
                    subtitle = "Automated visual duplicate analyzer",
                    accentColor = CyberPink,
                    icon = Icons.Default.Image,
                    infoText = "Identify duplicates wasting memory",
                    glowDotColor = CyberPink
                )
                1 -> ShowcaseSlideItem(
                    title = "Oversized Videos",
                    subtitle = "Detect files wasting vital storage space",
                    accentColor = CyberGreen,
                    icon = Icons.Default.VideoLibrary,
                    infoText = "Found ${stats.largeFilesCount} files larger than 100MB",
                    glowDotColor = CyberGreen
                )
                2 -> ShowcaseSlideItem(
                    title = "Document Archives",
                    subtitle = "Identify junk cache and pdf duplications",
                    accentColor = CyberTeal,
                    icon = Icons.Default.Article,
                    infoText = "Scanning PDF, logs, and caches",
                    glowDotColor = CyberTeal
                )
            }
        }
    }
}

@Composable
fun ShowcaseSlideItem(
    title: String,
    subtitle: String,
    accentColor: Color,
    icon: ImageVector,
    infoText: String,
    glowDotColor: Color
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        val infiniteTransition = rememberInfiniteTransition(label = "pulse")
        val glowScale by infiniteTransition.animateFloat(
            initialValue = 0.8f,
            targetValue = 1.2f,
            animationSpec = infiniteRepeatable(
                animation = tween(1800, easing = EaseInOut),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bubbleGlow"
        )

        Box(
            modifier = Modifier
                .size(100.dp)
                .align(Alignment.CenterEnd)
                .graphicsLayer {
                    scaleX = glowScale
                    scaleY = glowScale
                    alpha = 0.15f
                }
                .background(
                    Brush.radialGradient(
                        colors = listOf(glowDotColor, Color.Transparent)
                    )
                )
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(accentColor, CircleShape)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        ),
                        color = TextPrimary
                    )
                }
                
                Spacer(modifier = Modifier.height(6.dp))
                
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                
                Spacer(modifier = Modifier.height(14.dp))
                
                Surface(
                    color = SurfaceDarkVariant,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.5.dp, accentColor.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = infoText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(accentColor.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                    .border(1.dp, accentColor.copy(alpha = 0.3f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }
}

@Composable
fun HomeScreenHeader(
    onRefresh: () -> Unit,
    isScanning: Boolean,
    onClearChat: () -> Unit,
    isChatActive: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "ClawFiles.",
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.SansSerif,
                letterSpacing = (-1).sp
            ),
            color = TextPrimary
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isChatActive) {
                // Elegant restart / trash button to clear conversational states
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(SurfaceDark)
                        .bounceClick {
                            onClearChat()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reset Chat",
                        tint = CyberTeal,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Notification / Sync Bell with badge indicator
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(SurfaceDark)
                    .bounceClick {
                        onRefresh()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isScanning) Icons.Default.Sync else Icons.Default.Notifications,
                    contentDescription = "Sync",
                    tint = TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
                if (!isScanning && !isChatActive) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(CyberOrange, CircleShape)
                            .align(Alignment.TopEnd)
                            .offset(x = (-12).dp, y = (12).dp)
                    )
                }
            }

            // User Profile avatar layout
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, CyberGreen, CircleShape)
                    .background(SurfaceDarkVariant),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "JD",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp
                    ),
                    color = CyberGreen
                )
            }
        }
    }
}

@Composable
fun HomeScreenContent(
    viewModel: MainViewModel,
    stats: StorageStatistics,
    isScanning: Boolean,
    onRefreshTriggered: () -> Unit
) {
    val chatMessages by viewModel.chatMessages.collectAsState()
    val isThinking by viewModel.isThinking.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var textInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Auto-scroll on new message
    LaunchedEffect(chatMessages.size, isThinking) {
        if (chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(chatMessages.lastIndex)
        }
    }

    val isChatActive = chatMessages.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBg)
    ) {
        HomeScreenHeader(
            onRefresh = onRefreshTriggered,
            isScanning = isScanning,
            onClearChat = { viewModel.resetChat() },
            isChatActive = isChatActive
        )

        if (isThinking) {
            LaserScannerAnimation()
        } else {
            HorizontalDivider(color = SurfaceDarkVariant, thickness = 1.dp)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (!isChatActive) {
                // ChatGPT clean minimalist layout landing screen
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DarkBg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Top
                ) {
                    Spacer(modifier = Modifier.height(12.dp))

                    // Rotating visual file image showcase animation
                    TopImageShowcaseAnimation(stats = stats)

                    Spacer(modifier = Modifier.height(28.dp))

                    // ChatGPT style minimal logo header
                    Icon(
                        imageVector = Icons.Default.SmartToy,
                        contentDescription = "Search Claw",
                        tint = CyberTeal,
                        modifier = Modifier
                            .size(54.dp)
                            .shadow(24.dp, shape = CircleShape, spotColor = CyberTeal)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "How can I filter your files?",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 22.sp
                        ),
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "Ask Claw anything about storage space, large videos or duplicates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 40.dp)
                    )

                    Spacer(modifier = Modifier.height(32.dp))

                    // Minimal custom grid/chips of ChatGPT suggestions
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val prompts = listOf(
                            "🔍 Scan and find duplicates",
                            "📦 Show large files over 100MB",
                            "🖼️ List screenshots",
                            "📁 Analyze downloads folder"
                        )

                        prompts.forEach { pText ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bounceClick {
                                        val actualQuery = when (pText) {
                                            "🔍 Scan and find duplicates" -> "find duplicate files"
                                            "📦 Show large files over 100MB" -> "show large files"
                                            "🖼️ List screenshots" -> "show screenshots"
                                            else -> "show downloads folder"
                                        }
                                        viewModel.sendChatMessage(actualQuery)
                                    }
                                    .background(SurfaceDark, RoundedCornerShape(16.dp))
                                    .border(0.5.dp, SurfaceDarkVariant, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = pText,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.2.sp
                                    ),
                                    color = TextPrimary
                                )
                                Icon(
                                    imageVector = Icons.Default.ArrowForward,
                                    contentDescription = "Run",
                                    tint = CyberTeal,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                // The active Chat Screen view directly hosted here
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("chat_messages_scroller"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(chatMessages) { idx, msg ->
                        StaggeredSlideUpEffect {
                            ChatMessageBubble(
                                message = msg,
                                onDeleteTriggered = { fileIds ->
                                    viewModel.deleteFiles(context, fileIds)
                                }
                            )
                        }
                    }

                    if (isThinking) {
                        item {
                            AIThinkingBubble()
                        }
                    }
                }
            }
        }

        // ChatGPT style minimalist keyboard input bar (always sticky at bottom of Assistant!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = textInput,
                onValueChange = { textInput = it },
                placeholder = {
                    Text(
                        "Search or ask Claw something...",
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_input_field"),
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyberTeal,
                    unfocusedBorderColor = SurfaceDarkVariant,
                    focusedContainerColor = SurfaceDark,
                    unfocusedContainerColor = SurfaceDark,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                maxLines = 3,
                trailingIcon = {
                    if (textInput.isNotEmpty()) {
                        IconButton(
                            onClick = { textInput = "" }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear",
                                tint = TextSecondary
                            )
                        }
                    }
                }
            )

            FloatingActionButton(
                onClick = {
                    if (textInput.trim().isNotEmpty()) {
                        val toSend = textInput
                        textInput = ""
                        viewModel.sendChatMessage(toSend)
                    }
                },
                containerColor = CyberTeal,
                contentColor = Color.Black,
                shape = CircleShape,
                modifier = Modifier
                    .size(48.dp)
                    .bounceClick()
                    .testTag("chat_send_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Send,
                    contentDescription = "Send",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

// -------------------------------------------------------------
// 3. Full-Screen AI Chat Screen Portals
// -------------------------------------------------------------
@Composable
fun AIChatScreenContent(
    viewModel: MainViewModel,
    filesContext: List<FileItem>
) {
    val chatMessages by viewModel.chatMessages.collectAsState()
    val isThinking by viewModel.isThinking.collectAsState()
    val listState = rememberLazyListState()

    var textInput by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // Automatically scroll to bottom on new messages
    LaunchedEffect(chatMessages.size, isThinking) {
        if (chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(chatMessages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBg)
    ) {
        // Chat Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(CyberGreen.copy(alpha = 0.15f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.SmartToy,
                    contentDescription = "AI Agent",
                    tint = CyberGreen,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column {
                Text(
                    text = "Claw Assistant",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary
                )
                
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(CyberGreen, CircleShape)
                    )
                    Text(
                        text = "Realtime storage model active",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        // Horizontal scanner line sweep simulation if AI is Thinking
        if (isThinking) {
            LaserScannerAnimation()
        } else {
            Divider(color = SurfaceDarkVariant, thickness = 1.dp)
        }

        // Scrolling Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("chat_messages_scroller"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(chatMessages) { index, msg ->
                // Staggered enter effect calculations
                StaggeredSlideUpEffect {
                    ChatMessageBubble(
                        message = msg,
                        onDeleteTriggered = { fileIds ->
                            viewModel.deleteFiles(context, fileIds)
                        }
                    )
                }
            }
            
            if (isThinking) {
                item {
                    AIThinkingBubble()
                }
            }
        }

        // Input Box Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = textInput,
                onValueChange = { textInput = it },
                placeholder = {
                    Text(
                        "Analyze my space...",
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_input_field"),
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyberTeal,
                    unfocusedBorderColor = SurfaceDarkVariant,
                    focusedContainerColor = SurfaceDark,
                    unfocusedContainerColor = SurfaceDark,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                maxLines = 3,
                trailingIcon = {
                    if (textInput.isNotEmpty()) {
                        IconButton(
                            onClick = { textInput = "" }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear",
                                tint = TextSecondary
                            )
                        }
                    }
                }
            )

            FloatingActionButton(
                onClick = {
                    if (textInput.trim().isNotEmpty()) {
                        val toSend = textInput
                        textInput = ""
                        viewModel.sendChatMessage(toSend)
                    }
                },
                containerColor = CyberTeal,
                contentColor = Color.Black,
                shape = CircleShape,
                modifier = Modifier
                    .size(48.dp)
                    .bounceClick()
                    .testTag("chat_send_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Send,
                    contentDescription = "Send",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun LaserScannerAnimation() {
    val infiniteTransition = rememberInfiniteTransition(label = "laser")
    val offsetX by infiniteTransition.animateFloat(
        initialValue = -1.0f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "laserSweep"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(SurfaceDarkVariant)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.25f)
                .align(Alignment.Center)
                .graphicsLayer {
                    translationX = offsetX * 250f
                }
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, CyberGreen, Color.Transparent)
                    )
                )
        )
    }
}

@Composable
fun StaggeredSlideUpEffect(
    content: @Composable () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(80)
        visible = true
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { 40 },
            animationSpec = spring(stiffness = Spring.StiffnessLow, dampingRatio = Spring.DampingRatioMediumBouncy)
        ) + fadeIn(animationSpec = tween(250)),
        exit = fadeOut(animationSpec = tween(150))
    ) {
        content()
    }
}

@Composable
fun ChatMessageBubble(
    message: ChatMessage,
    onDeleteTriggered: (List<String>) -> Unit
) {
    val isUser = message.sender == "USER"
    val align = if (isUser) Alignment.End else Alignment.Start
    val bg = if (isUser) SurfaceDarkVariant else SurfaceDark
    val borderBrush = if (isUser) {
        BorderStroke(1.dp, TextMuted)
    } else {
        BorderStroke(1.dp, CyberGreenMuted)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth(),
        horizontalAlignment = align
    ) {
        Row(
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            modifier = Modifier.fillMaxWidth(0.9f)
        ) {
            if (!isUser) {
                Box(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(32.dp)
                        .background(CyberGreen.copy(alpha = 0.1f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SmartToy,
                        contentDescription = "Claw Assistant Avatar",
                        tint = CyberGreen,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = if (isUser) 16.dp else 4.dp,
                    bottomEnd = if (isUser) 4.dp else 16.dp
                ),
                color = bg,
                border = borderBrush,
                modifier = Modifier.shadow(2.dp, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(
                        text = message.text,
                        color = TextPrimary,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp)
                    )

                    // If message contains matched storage files list from scanning, show beautiful cards inside it!
                    if (message.matchingFiles.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        
                        Text(
                            text = "Scanned Matches:",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = CyberGreen
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        // Carousel or small scrolling vertical column
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            message.matchingFiles.take(4).forEach { file ->
                                ScaledFileItemCard(file, onDelete = {
                                    onDeleteTriggered(listOf(file.id))
                                })
                            }
                            
                            if (message.matchingFiles.size > 4) {
                                Text(
                                    text = "+ ${message.matchingFiles.size - 4} more files identified below.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }

                        // Suggested trigger button block (Quick clean-up)
                        if (message.suggestedAction == "DELETE" || message.matchingFiles.any { it.isDuplicate }) {
                            val targetFileIds = message.matchingFiles.map { it.id }
                            val combinedSizeSum = getFormattedBytes(message.matchingFiles.sumOf { it.size })

                            Spacer(modifier = Modifier.height(14.dp))
                            
                            Button(
                                onClick = { onDeleteTriggered(targetFileIds) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AlertRed,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bounceClick()
                                    .testTag("bulk_delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Clean",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Clean matches ($combinedSizeSum)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }
        
        Text(
            text = formatTimestamp(message.timestamp),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.padding(top = 4.dp, start = if (isUser) 0.dp else 40.dp, end = if (isUser) 4.dp else 0.dp)
        )
    }
}

@Composable
fun AIThinkingBubble() {
    Row(
        modifier = Modifier
            .fillMaxWidth(0.9f),
        horizontalArrangement = Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .padding(end = 8.dp)
                .size(32.dp)
                .background(CyberGreen.copy(alpha = 0.1f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.SmartToy,
                contentDescription = "Thinking",
                tint = CyberGreen,
                modifier = Modifier.size(16.dp)
            )
        }

        Surface(
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 4.dp),
            color = SurfaceDark,
            border = BorderStroke(1.dp, CyberTeal.copy(alpha = 0.4f)),
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Analyzing file maps",
                    color = TextSecondary,
                    fontSize = 14.sp
                )

                // Typing Dots animation state
                val infiniteTransition = rememberInfiniteTransition(label = "dots")
                val animatedProgress by infiniteTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 3f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1200, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "dotsProgress"
                )

                Row {
                    repeat(3) { index ->
                        val alpha = if (animatedProgress.toInt() == index) 1f else 0.3f
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .size(5.dp)
                                .graphicsLayer { this.alpha = alpha }
                                .background(CyberTeal, CircleShape)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ScaledFileItemCard(
    file: FileItem,
    onDelete: () -> Unit
) {
    val categoryTint = when (file.category) {
        "Videos" -> CyberGreen
        "Screenshots" -> CyberPink
        "Downloads" -> CyberTeal
        "Documents" -> CyberOrange
        else -> TextSecondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceDarkVariant)
            .border(0.5.dp, categoryTint.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(categoryTint.copy(alpha = 0.12f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (file.category) {
                        "Videos" -> Icons.Default.VideoLibrary
                        "Screenshots" -> Icons.Default.Image
                        "Downloads" -> Icons.Default.InsertDriveFile
                        "Documents" -> Icons.Default.Description
                        else -> Icons.Default.Folder
                    },
                    contentDescription = file.category,
                    tint = categoryTint,
                    modifier = Modifier.size(16.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = file.name,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = file.sizeFormatted,
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    
                    if (file.isDuplicate) {
                        Box(
                            modifier = Modifier
                                .background(CyberOrange.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "DUP",
                                color = CyberOrange,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }

                    if (file.isLargeFile) {
                        Box(
                            modifier = Modifier
                                .background(AlertRed.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Oversized",
                                color = AlertRed,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }
        }

        IconButton(
            onClick = onDelete,
            modifier = Modifier
                .size(32.dp)
                .background(SurfaceDark, CircleShape)
                .border(0.5.dp, TextMuted.copy(alpha = 0.4f), CircleShape)
        ) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = "Delete File",
                tint = AlertRed,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

private fun formatTimestamp(timeMs: Long): String {
    val formatter = SimpleDateFormat("h:mm a", Locale.getDefault())
    return formatter.format(Date(timeMs))
}

// -------------------------------------------------------------
// 4. Local Search & File Browser Screen Content
// -------------------------------------------------------------
@Composable
fun SearchScreenContent(
    stats: StorageStatistics,
    onFileClicked: (FileItem) -> Unit,
    onAIQueryTriggered: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    
    // Sort logic: 0 = Size (Desc), 1 = Name, 2 = Date (Newest)
    var activeSortFilter by remember { mutableIntStateOf(0) }

    val filteredList = remember(stats.fileItems, searchQuery, activeSortFilter) {
        val matches = stats.fileItems.filter { item ->
            searchQuery.isEmpty() ||
            item.name.contains(searchQuery, ignoreCase = true) ||
            item.extension.contains(searchQuery, ignoreCase = true) ||
            item.category.contains(searchQuery, ignoreCase = true)
        }
        
        when (activeSortFilter) {
            0 -> matches.sortedByDescending { it.size }
            1 -> matches.sortedBy { it.name.lowercase() }
            2 -> matches.sortedByDescending { it.lastModified }
            else -> matches
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBg)
    ) {
        // Search Header Title
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Index Center",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary
            )
            
            Text(
                text = "${filteredList.size} items",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        // Live text filter
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search files by extension or name...", color = TextSecondary, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.FilterList, contentDescription = "Wildcard", tint = CyberTeal) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextSecondary)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .testTag("local_search_input"),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SurfaceDark,
                unfocusedContainerColor = SurfaceDark,
                focusedBorderColor = CyberTeal,
                unfocusedBorderColor = SurfaceDarkVariant,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            )
        )

        // Filter chips list Row
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            item {
                FilterStateChip(
                    text = "Oversized First",
                    selected = activeSortFilter == 0,
                    onClick = { activeSortFilter = 0 }
                )
            }
            item {
                FilterStateChip(
                    text = "Name A-Z",
                    selected = activeSortFilter == 1,
                    onClick = { activeSortFilter = 1 }
                )
            }
            item {
                FilterStateChip(
                    text = "Newest First",
                    selected = activeSortFilter == 2,
                    onClick = { activeSortFilter = 2 }
                )
            }
            item {
                FilterStateChip(
                    text = "Duplicates Only",
                    selected = searchQuery == "duplicate",
                    onClick = {
                        searchQuery = if (searchQuery == "duplicate") "" else "duplicate"
                    }
                )
            }
        }

        Divider(color = SurfaceDarkVariant, thickness = 1.dp)

        // Scanned items list
        if (filteredList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SearchOff,
                        contentDescription = "Empty",
                        tint = TextMuted,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "No indexed files found matching criteria.",
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { onAIQueryTriggered("find duplicate screenshots") },
                        colors = ButtonDefaults.buttonColors(containerColor = SurfaceDarkVariant, contentColor = CyberGreen),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Ask AI to find screenshots")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredList) { file ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bounceClick { onFileClicked(file) }
                            .background(SurfaceDark, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(SurfaceDarkVariant, RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when (file.category) {
                                        "Videos" -> Icons.Default.VideoLibrary
                                        "Screenshots" -> Icons.Default.Image
                                        "Downloads" -> Icons.Default.InsertDriveFile
                                        "Documents" -> Icons.Default.Description
                                        else -> Icons.Default.Folder
                                    },
                                    contentDescription = file.name,
                                    tint = CyberTeal,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${file.category} • ${file.sizeFormatted}",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        if (file.isDuplicate || file.isLargeFile) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (file.isLargeFile) AlertRed.copy(alpha = 0.15f) else CyberOrange.copy(alpha = 0.15f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (file.isLargeFile) "Oversized" else "Duplicate",
                                    color = if (file.isLargeFile) AlertRed else CyberOrange,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FilterStateChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) CyberTeal.copy(alpha = 0.15f) else SurfaceDark,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) CyberTeal else SurfaceDarkVariant
        ),
        modifier = Modifier.bounceClick(onClick)
    ) {
        Text(
            text = text,
            color = if (selected) CyberTeal else TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

// -------------------------------------------------------------
// 5. Shared Navigation components
// -------------------------------------------------------------
@Composable
fun BottomNavigationBar(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit
) {
    NavigationBar(
        containerColor = SurfaceDark,
        tonalElevation = 8.dp,
        modifier = Modifier.testTag("app_bottom_nav_bar")
    ) {
        NavigationBarItem(
            selected = selectedTab == 0,
            onClick = { onTabSelected(0) },
            icon = {
                Box {
                    Icon(Icons.Default.SmartToy, contentDescription = "Assistant")
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(CyberTeal, CircleShape)
                            .align(Alignment.TopEnd)
                            .offset(x = 2.dp, y = (-2).dp)
                    )
                }
            },
            label = { Text("Assistant") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = CyberTeal,
                selectedTextColor = CyberTeal,
                indicatorColor = CyberTeal.copy(alpha = 0.12f),
                unselectedIconColor = TextSecondary,
                unselectedTextColor = TextSecondary
            )
        )

        NavigationBarItem(
            selected = selectedTab == 1,
            onClick = { onTabSelected(1) },
            icon = { Icon(Icons.Default.Folder, contentDescription = "Browse") },
            label = { Text("Browse") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = CyberGreen,
                selectedTextColor = CyberGreen,
                indicatorColor = CyberGreen.copy(alpha = 0.12f),
                unselectedIconColor = TextSecondary,
                unselectedTextColor = TextSecondary
            )
        )
    }
}

private fun getFormattedBytes(size: Long): String {
    if (size <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    val digitGroups = (Math.log10(size.toDouble()) / Math.log10(1024.0)).toInt().coerceAtMost(3)
    return String.format(Locale.ROOT, "%.1f %s", size / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}

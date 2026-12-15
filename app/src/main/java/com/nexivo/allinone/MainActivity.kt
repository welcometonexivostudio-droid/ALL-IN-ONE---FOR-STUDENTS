package com.nexivo.allinone

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { Home, Calculator, Converter, ImageToPdf, PdfToImage, Ocr, Timer, Signature, Equation, MindMap , FlowMaker , FlashMaker , DocConv , Annotator , FormFiller , PageNumbers , GrammarCheck, PresMaker , Certificate , BulkCert , CertRegistry }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                AppRoot()
            }
        }
    }
}

@Composable
fun AppRoot() {
    var screen by remember { mutableStateOf(Screen.Home) }

    BackHandler(enabled = screen != Screen.Home) {
        screen = Screen.Home
    }

    when (screen) {
        Screen.PresMaker -> PresentationScreen(onBack = { screen = Screen.Home })
        Screen.Home -> HomeScreen(onOpen = { screen = it })
        Screen.Ocr -> OcrScreen()
        Screen.MindMap -> MindMapScreen()
        Screen.Equation -> EquationScreen()
        Screen.Signature -> SignatureScreen()
        Screen.Timer -> TimerScreen()
        Screen.GrammarCheck -> GrammarScreen(onBack = { screen = Screen.Home })
        Screen.PageNumbers -> PageNumberScreen(onBack = { screen = Screen.Home })
        Screen.Certificate -> CertificateScreen(onBack = { screen = Screen.Home })
        Screen.CertRegistry -> CertRegistryScreen(onBack = { screen = Screen.Home })
        Screen.BulkCert -> BulkCertScreen(onBack = { screen = Screen.Home })
        Screen.FormFiller -> FormFillerScreen(onBack = { screen = Screen.Home })
        Screen.Annotator -> AnnotatorScreen(onBack = { screen = Screen.Home })
        Screen.DocConv -> DocConvertScreen(onBack = { screen = Screen.Home })
        Screen.FlowMaker -> FlowchartScreen(onBack = { screen = Screen.Home })
        Screen.FlashMaker -> FlashcardScreen(onBack = { screen = Screen.Home })
        Screen.Calculator -> CalculatorScreen(
            onBack = { screen = Screen.Home },
            onConverter = { screen = Screen.Converter }
        )
        Screen.Converter -> ConverterScreen(onBack = { screen = Screen.Home })
        Screen.ImageToPdf -> ImageToPdfScreen(onBack = { screen = Screen.Home })
        Screen.PdfToImage -> PdfToImageScreen(onBack = { screen = Screen.Home })
    }
}

@Composable
fun HomeScreen(onOpen: (Screen) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // The update check exists only in test builds (it needs the repo name from GitHub Actions).
    val updatesEnabled = BuildConfig.UPDATE_CHECK && BuildConfig.UPDATE_REPO.isNotEmpty()
    var update by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }

    fun checkForUpdate() {
        update = UpdateState.Checking
        scope.launch {
            update = try {
                val info = withContext(Dispatchers.IO) { UpdateChecker.fetchLatest(BuildConfig.UPDATE_REPO) }
                if (info.build > BuildConfig.VERSION_CODE) UpdateState.Available(info) else UpdateState.UpToDate
            } catch (e: Exception) {
                UpdateState.Failed(e.message ?: "No connection")
            }
        }
    }

    LaunchedEffect(Unit) {
        if (updatesEnabled) checkForUpdate()
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            Text(
                "All in One",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Simple tools for students  ·  v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (updatesEnabled) {
                    TextButton(
                        onClick = { checkForUpdate() },
                        enabled = update != UpdateState.Checking
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_download),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Update")
                    }
                }
            }

            if (updatesEnabled) {
                when (val state = update) {
                    is UpdateState.Available -> {
                        Spacer(modifier = Modifier.height(8.dp))
                        UpdateCard(state.info) { FileUtils.openLink(context, state.info.downloadUrl) }
                    }
                    UpdateState.Checking -> StatusLine("Checking for updates…")
                    UpdateState.UpToDate -> StatusLine("You have the latest version.")
                    is UpdateState.Failed -> StatusLine("Couldn't check for updates (${state.reason}).")
                    UpdateState.Idle -> {}
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Adaptive grid: 2 columns on most phones, more on tablets.
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 170.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    ToolCard(
                        title = "Calculator",
                        subtitle = "Scientific, history, memory",
                        iconRes = R.drawable.ic_calculator,
                        gradient = listOf(BrandBlue, BrandTeal)
                    ) { onOpen(Screen.Calculator) }
                }
                item {
                    ToolCard(
                        title = "Unit converter",
                        subtitle = "Length, mass, temperature, files",
                        iconRes = R.drawable.ic_ruler,
                        gradient = listOf(BrandOrange, BrandCoral)
                    ) { onOpen(Screen.Converter) }
                }
                item {
                    ToolCard(
                        title = "Image to PDF",
                        subtitle = "Camera, scan look, size limit",
                        iconRes = R.drawable.ic_image_to_pdf,
                        gradient = listOf(BrandCoral, BrandOrange)
                    ) { onOpen(Screen.ImageToPdf) }
                }
                item {
                    ToolCard(
                        title = "PDF to Image",
                        subtitle = "Pick pages, JPG or PNG, ZIP",
                        iconRes = R.drawable.ic_pdf_to_image,
                        gradient = listOf(BrandTeal, BrandBlue)
                    ) { onOpen(Screen.PdfToImage) }
                }
                item {
                    ToolCard(
                        title = "Image to Text (OCR)",
                        subtitle = "Photos, notes, documents",
                        iconRes = R.drawable.ic_image_to_pdf,
                        gradient = listOf(BrandBlue, BrandCoral)
                    ) { onOpen(Screen.Ocr) }
                }
                item {
                    ToolCard(
                        title = "Signature Maker",
                        subtitle = "Draw, type or upload, PNG",
                        iconRes = R.drawable.ic_signature,
                        gradient = listOf(BrandCoral, BrandBlue)
                    ) { onOpen(Screen.Signature) }
                }
                item {
                    ToolCard(
                        title = "Equation Editor",
                        subtitle = "Type, preview, PNG and PDF",
                        iconRes = R.drawable.ic_equation,
                        gradient = listOf(BrandBlue, BrandTeal)
                    ) { onOpen(Screen.Equation) }
                }
                item {
                    ToolCard(
                        title = "Mind Map Maker",
                        subtitle = "Chapters, concepts, revision",
                        iconRes = R.drawable.ic_mindmap,
                        gradient = listOf(BrandTeal, BrandCoral)
                    ) { onOpen(Screen.MindMap) }
                }
                item {
                    ToolCard(
                        title = "Stopwatch & Study Timer",
                        subtitle = "Stopwatch, countdown, Pomodoro",
                        iconRes = R.drawable.ic_timer,
                        gradient = listOf(BrandTeal, BrandOrange)
                    ) { onOpen(Screen.Timer) }
                }
                item {
                    ToolCard(
                        title = "Grammar Checker",
                        subtitle = "Spelling, punctuation and grammar",
                        iconRes = R.drawable.ic_magic,
                        gradient = listOf(BrandBlue, BrandTeal)
                    ) { onOpen(Screen.GrammarCheck) }
                }
                item {
                    ToolCard(
                        title = "PDF Page Numbering",
                        subtitle = "Page numbers, headers and footers",
                        iconRes = R.drawable.ic_label,
                        gradient = listOf(BrandTeal, BrandCoral)
                    ) { onOpen(Screen.PageNumbers) }
                }
                item {
                    ToolCard(
                        title = "Certificate Maker",
                        subtitle = "Achievement and participation certificates",
                        iconRes = R.drawable.ic_certificate,
                        gradient = listOf(BrandBlue, BrandTeal)
                    ) { onOpen(Screen.Certificate) }
                }
                item {
                    ToolCard(
                        title = "Certificate Registry",
                        subtitle = "Check and export issued certificates",
                        iconRes = R.drawable.ic_check,
                        gradient = listOf(BrandTeal, BrandBlue)
                    ) { onOpen(Screen.CertRegistry) }
                }
                item {
                    ToolCard(
                        title = "Bulk Certificates",
                        subtitle = "CSV or Excel to a ZIP of PDFs",
                        iconRes = R.drawable.ic_zip,
                        gradient = listOf(BrandOrange, BrandCoral)
                    ) { onOpen(Screen.BulkCert) }
                }
                item {
                    ToolCard(
                        title = "PDF Form Filler",
                        subtitle = "Fill forms, add text, sign",
                        iconRes = R.drawable.ic_list_add,
                        gradient = listOf(BrandCoral, BrandOrange)
                    ) { onOpen(Screen.FormFiller) }
                }
                item {
                    ToolCard(
                        title = "PDF Annotator",
                        subtitle = "Highlight, underline, draw, comment",
                        iconRes = R.drawable.ic_edit,
                        gradient = listOf(BrandTeal, BrandBlue)
                    ) { onOpen(Screen.Annotator) }
                }
                item {
                    ToolCard(
                        title = "Document Converter",
                        subtitle = "DOCX, PPTX, XLSX, PDF and more",
                        iconRes = R.drawable.ic_swap,
                        gradient = listOf(BrandBlue, BrandOrange)
                    ) { onOpen(Screen.DocConv) }
                }
                item {
                    ToolCard(
                        title = "Flowchart Maker",
                        subtitle = "Process, science and logic charts",
                        iconRes = R.drawable.ic_flow,
                        gradient = listOf(BrandTeal, BrandCoral)
                    ) { onOpen(Screen.FlowMaker) }
                }
                item {
                    ToolCard(
                        title = "Flashcard Creator",
                        subtitle = "Custom Q&A cards for revision",
                        iconRes = R.drawable.ic_cards,
                        gradient = listOf(BrandCoral, BrandBlue)
                    ) { onOpen(Screen.FlashMaker) }
                }
                item {
                    ToolCard(
                        title = "Presentation Maker",
                        subtitle = "Slides for school projects",
                        iconRes = R.drawable.ic_presentation,
                        gradient = listOf(BrandOrange, BrandCoral)
                    ) { onOpen(Screen.PresMaker) }
                }
            }
        }
    }
}

@Composable
private fun StatusLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun UpdateCard(info: UpdateInfo, onDownload: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                "Update available: build ${info.build}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Download it, open the file and tap Install. It installs over this app and your history stays.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(8.dp))
            ActionButton("Download update", R.drawable.ic_download, onClick = onDownload)
        }
    }
}

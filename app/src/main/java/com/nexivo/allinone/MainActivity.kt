package com.nexivo.allinone

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

enum class Screen { Home, Calculator, ImageToPdf, PdfToImage }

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
        Screen.Home -> HomeScreen(onOpen = { screen = it })
        Screen.Calculator -> CalculatorScreen(onBack = { screen = Screen.Home })
        Screen.ImageToPdf -> ImageToPdfScreen(onBack = { screen = Screen.Home })
        Screen.PdfToImage -> PdfToImageScreen(onBack = { screen = Screen.Home })
    }
}

@Composable
fun HomeScreen(onOpen: (Screen) -> Unit) {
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
            Text(
                "Simple tools for students",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
                        subtitle = "Quick everyday maths",
                        iconRes = R.drawable.ic_calculator,
                        gradient = listOf(BrandBlue, BrandTeal)
                    ) { onOpen(Screen.Calculator) }
                }
                item {
                    ToolCard(
                        title = "Image to PDF",
                        subtitle = "Photos into one PDF",
                        iconRes = R.drawable.ic_image_to_pdf,
                        gradient = listOf(BrandCoral, BrandOrange)
                    ) { onOpen(Screen.ImageToPdf) }
                }
                item {
                    ToolCard(
                        title = "PDF to Image",
                        subtitle = "Save PDF pages as photos",
                        iconRes = R.drawable.ic_pdf_to_image,
                        gradient = listOf(BrandTeal, BrandBlue)
                    ) { onOpen(Screen.PdfToImage) }
                }
            }
        }
    }
}

package com.chesslens.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chesslens.app.ui.MainViewModel
import com.chesslens.app.ui.screens.AnalysisScreen
import com.chesslens.app.ui.theme.ChessLensTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ChessLensTheme {
                val vm: MainViewModel = viewModel()
                AnalysisScreen(vm = vm)
            }
        }
    }
}

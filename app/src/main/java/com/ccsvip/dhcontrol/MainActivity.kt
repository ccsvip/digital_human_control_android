package com.ccsvip.dhcontrol

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ccsvip.dhcontrol.ui.DhApp
import com.ccsvip.dhcontrol.ui.DhTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DhTheme {
                val model: AppModel = viewModel()
                DhApp(model)
            }
        }
    }
}

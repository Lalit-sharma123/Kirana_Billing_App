package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.KiranaDatabase
import com.example.data.repository.KiranaRepository
import com.example.data.session.SessionPreferences
import com.example.ui.KiranaApp
import com.example.ui.KiranaViewModel
import com.example.ui.admin.AdminViewModel
import com.example.ui.theme.KiranaHubTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val db = KiranaDatabase.getInstance(applicationContext)
        val repository = KiranaRepository(db.kiranaDao())
        val sessionPreferences = SessionPreferences(applicationContext)

        setContent {
            val viewModel: KiranaViewModel = viewModel(
                factory = KiranaViewModel.Factory(repository, sessionPreferences)
            )
            val adminViewModel: AdminViewModel = viewModel(
                factory = AdminViewModel.Factory(repository, sessionPreferences)
            )
            val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()
            val useDarkTheme = sessionState.darkTheme || isSystemInDarkTheme()

            KiranaHubTheme(darkTheme = useDarkTheme) {
                KiranaApp(viewModel = viewModel, adminViewModel = adminViewModel)
            }
        }
    }
}

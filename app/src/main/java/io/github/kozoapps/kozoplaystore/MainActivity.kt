package io.github.kozoapps.kozoplaystore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kozoapps.kozoplaystore.ui.KozoStoreRoot
import io.github.kozoapps.kozoplaystore.ui.StoreViewModel
import io.github.kozoapps.kozoplaystore.ui.UiEffect
import io.github.kozoapps.kozoplaystore.ui.theme.KozoPlayStoreTheme

class MainActivity : ComponentActivity() {

    private val viewModel: StoreViewModel by viewModels {
        StoreViewModel.factory((application as KozoPlayStoreApp).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            KozoPlayStoreTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(viewModel) {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            is UiEffect.LaunchIntent -> {
                                runCatching { startActivity(effect.intent) }
                                    .onFailure { err ->
                                        snackbarHostState.showSnackbar(
                                            err.message ?: "Unable to open system activity."
                                        )
                                    }
                            }

                            is UiEffect.ShowMessage -> {
                                snackbarHostState.showSnackbar(effect.message)
                            }
                        }
                    }
                }

                KozoStoreRoot(
                    uiState = uiState,
                    snackbarHostState = snackbarHostState,
                    viewModel = viewModel,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }
}

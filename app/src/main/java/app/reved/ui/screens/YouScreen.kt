package app.reved.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.reved.AppState
import app.reved.ui.components.Eyebrow
import app.reved.ui.components.RevedCard

@Composable
fun VaultScreen(contentPadding: PaddingValues) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp),
    ) {
        Text("Cool-off vault", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "Savings that take 24 hours to leave. Long enough for the pressure to pass, and for someone you trust to cancel.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        RevedCard(color = MaterialTheme.colorScheme.secondaryContainer) {
            androidx.compose.material3.Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.height(10.dp))
            Eyebrow("Coming in a later build")
            Spacer(Modifier.height(6.dp))
            Text(
                "Built on a Squads multisig with a time lock, on Solana devnet for the demo.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
fun YouScreen(
    state: AppState,
    contentPadding: PaddingValues,
    onCurrency: (String) -> Unit,
    onApiBase: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    var currency by rememberSaveable(state.currency) { mutableStateOf(state.currency.uppercase()) }
    var api by rememberSaveable(state.apiBase) { mutableStateOf(state.apiBase) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp),
    ) {
        Text("You", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(20.dp))
        RevedCard {
            Eyebrow("Wallet")
            Spacer(Modifier.height(6.dp))
            Text(state.address ?: "Not signed in", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onSignOut) { Text(if (state.signedIn) "Sign out" else "Sign in") }
        }
        Spacer(Modifier.height(12.dp))
        RevedCard {
            Eyebrow("Show amounts in")
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(currency, { currency = it.take(4) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Currency code, e.g. NGN") })
            TextButton(onClick = { onCurrency(currency) }) { Text("Save") }
        }
        if (app.reved.BuildConfig.DEBUG) {
        Spacer(Modifier.height(12.dp))
        RevedCard {
            Eyebrow("Reved server (debug builds only)")
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(api, { api = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Address") })
            TextButton(onClick = { onApiBase(api) }) { Text("Save") }
        }
        }
        Spacer(Modifier.height(24.dp))
    }
}

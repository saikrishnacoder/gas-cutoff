package com.gasguard.iot

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun LiveScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Live monitoring", style = MaterialTheme.typography.headlineMedium)
        Text("This offline edition runs the local simulation. Install the commissioned live edition to sign in to your site.")
        Button(onClick = onBack) { Text("Return") }
    }
}

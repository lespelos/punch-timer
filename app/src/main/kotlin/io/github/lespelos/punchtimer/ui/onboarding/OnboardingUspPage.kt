package io.github.lespelos.punchtimer.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.ui.theme.mainButtonColors

@Composable
fun OnboardingUspPage(
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    Scaffold { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onSkip, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.onboarding_action_skip))
            }
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.onboarding_usp_title), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.onboarding_usp_body), style = MaterialTheme.typography.bodyLarge)
            }
            Button(onClick = onNext, colors = mainButtonColors(), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.onboarding_action_next))
            }
        }
    }
}

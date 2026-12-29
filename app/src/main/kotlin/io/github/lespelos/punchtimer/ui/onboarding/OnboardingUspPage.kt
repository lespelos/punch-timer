package io.github.lespelos.punchtimer.ui.onboarding

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.ui.theme.mainButtonColors

/** Page 1: the music follows the rounds. [pageCount] is 1 below Android 13 (no dots, `Next` finishes). */
@Composable
fun OnboardingUspPage(
    onNext: () -> Unit,
    pageCount: Int = 2,
) {
    OnboardingPageLayout(
        pageIndex = 0,
        pageCount = pageCount,
        title = stringResource(R.string.onboarding_usp_title),
        body = stringResource(R.string.onboarding_usp_body),
        illustration = { MusicIllustration() },
    ) {
        Button(
            onClick = onNext,
            colors = mainButtonColors(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(R.string.onboarding_action_next))
        }
    }
}

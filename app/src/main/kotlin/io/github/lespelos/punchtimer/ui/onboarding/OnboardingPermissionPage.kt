package io.github.lespelos.punchtimer.ui.onboarding

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.ui.theme.mainButtonColors

/** Page 2 (Android 13+): why notifications, then the system dialog. Granting, refusing and `Not now` all complete. */
@Composable
fun OnboardingPermissionPage(
    onPermissionRequested: () -> Unit,
    onComplete: () -> Unit,
) {
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            onComplete()
        }

    OnboardingPageLayout(
        pageIndex = 1,
        pageCount = 2,
        title = stringResource(R.string.onboarding_permission_title),
        body = stringResource(R.string.onboarding_permission_body),
        illustration = { NotificationIllustration() },
    ) {
        Button(
            onClick = {
                onPermissionRequested()
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            colors = mainButtonColors(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(R.string.onboarding_action_enable_notifications))
        }
        TextButton(onClick = onComplete, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.onboarding_action_not_now))
        }
    }
}

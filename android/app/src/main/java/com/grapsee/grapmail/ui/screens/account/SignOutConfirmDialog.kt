package com.grapsee.grapmail.ui.screens.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.grapsee.grapmail.R
import com.grapsee.grapmail.ui.theme.Body
import com.grapsee.grapmail.ui.theme.BodyMedium
import com.grapsee.grapmail.ui.theme.Caption
import com.grapsee.grapmail.ui.theme.LocalPalette

/**
 * The sign-out confirmation (round8-spec §2.4): "Sign out of {address}?"
 * with one checkbox row, "Also remove from this device" (default OFF) and
 * its helper "You'll need to type your address next time."
 *
 * Unticked, the account stays remembered and the next sign-in is the
 * personal welcome-back ([com.grapsee.grapmail.data.RememberedAccounts],
 * reason `signed_out`). Ticked, the caller forgets the record and its photo
 * after the session is cleared. [onConfirm] receives the tick.
 *
 * The app's sign-out controls (mailbox drawer, account sheet, settings) all
 * call MainActivity's sign-out; that owner shows this dialog in front of it
 * — see docs/design/round8-wiring-android-B.md.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SignOutConfirmDialog(
    address: String,
    onConfirm: (removeFromDevice: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    var remove by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = palette.card) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.settings_leave), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
            Text(address, style = Body, color = palette.textSecondary)
            Spacer(Modifier.heightIn(min = 24.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(value = remove, role = Role.Checkbox, onValueChange = { remove = it }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The row is the toggle (and the TalkBack node); the box only draws.
                Checkbox(
                    checked = remove,
                    onCheckedChange = null,
                    colors = CheckboxDefaults.colors(
                        checkedColor = palette.primarySolid,
                        uncheckedColor = palette.textSecondary,
                        checkmarkColor = palette.onPrimary,
                    ),
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.padding(vertical = 4.dp)) {
                    Text(stringResource(R.string.wb_signout_also_remove), style = Body, color = palette.textPrimary)
                    Text(stringResource(R.string.wb_signout_also_remove_helper), style = Caption, color = palette.textSecondary)
                }
            }
            Spacer(Modifier.heightIn(min = 24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(
                        containerColor = palette.softFill, contentColor = palette.textPrimary)) {
                    Text(stringResource(R.string.wb_cancel), style = BodyMedium)
                }
                Button(onClick = { onConfirm(remove) }, modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(
                        containerColor = androidx.compose.ui.graphics.Color(0xFFD92D2D),
                        contentColor = androidx.compose.ui.graphics.Color.White)) {
                    Text(stringResource(R.string.wb_signout_confirm), style = BodyMedium)
                }
            }
        }
    }
}

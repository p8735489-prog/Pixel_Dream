package io.inkrealm.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.inkrealm.app.R
import io.inkrealm.app.i18n.tr

private const val GROUP = "281771980"

/** QQ 交流群二维码。 */
@Composable
fun GroupDialog(onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("交流群")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painterResource(R.drawable.qq_group), tr("交流群"),
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.FillWidth,
                )
            }
        },
        confirmButton = { AppTextButton(onClick = { clipboard.setText(AnnotatedString(GROUP)); onDismiss() }) { Text(tr("复制群号")) } },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(tr("关闭")) } },
    )
}

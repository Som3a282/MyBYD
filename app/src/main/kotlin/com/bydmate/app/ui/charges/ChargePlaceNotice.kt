package com.bydmate.app.ui.charges

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bydmate.app.R
import com.bydmate.app.ui.components.BydSecondaryButton
import com.bydmate.app.ui.theme.BydTheme

/** One line with two buttons, shown until the driver says where the last AC charge was. */
@Composable
fun ChargePlaceNotice(viewModel: ChargePlaceViewModel, onAnswered: () -> Unit = {}) {
    val waiting by viewModel.waiting.collectAsStateWithLifecycle()
    val charge = waiting ?: return
    val colors = BydTheme.colors
    val time = DateUtils.formatDateTime(
        LocalContext.current,
        charge.startTs,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .background(colors.cardSurface, RoundedCornerShape(16.dp))
            .heightIn(min = 64.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.charge_place_question, charge.kwhCharged ?: 0.0, time),
            color = colors.textPrimary,
            fontSize = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        BydSecondaryButton(stringResource(R.string.charge_place_home), { viewModel.answer(charge, public = false, onAnswered) })
        BydSecondaryButton(stringResource(R.string.charge_place_public), { viewModel.answer(charge, public = true, onAnswered) })
    }
}

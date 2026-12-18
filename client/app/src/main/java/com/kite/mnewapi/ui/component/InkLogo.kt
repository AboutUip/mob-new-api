package com.kite.mnewapi.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kite.mnewapi.R

val InkLogoSize = 164.dp

@Composable
fun InkLogo(
    modifier: Modifier = Modifier,
    size: Dp = InkLogoSize,
) {
    Image(
        painter = painterResource(R.drawable.ink_logo),
        contentDescription = null,
        modifier = modifier.size(size),
    )
}

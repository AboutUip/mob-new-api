package com.kite.mnewapi.ui.login

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kite.mnewapi.ui.component.InkField
import com.kite.mnewapi.ui.component.InkNotice
import com.kite.mnewapi.ui.component.InkPage

@Composable
fun AddressScreen(
    initialUrl: String,
    notice: String,
    onNoticeClear: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var url by rememberSaveable { mutableStateOf(initialUrl) }
    InkPage(
        title = "连接站点",
        supporting = "填写 new-api 的地址。验证通过后，再输入账号。",
        action = "继续",
        actionEnabled = url.isNotBlank(),
        onAction = { onSubmit(url) },
    ) {
        InkField(
            value = url,
            onValueChange = {
                url = it
                onNoticeClear()
            },
            label = "地址",
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit(url) }),
        )
        InkNotice(notice)
    }
}

@Composable
fun AccountScreen(
    initialUsername: String,
    initialPassword: String,
    site: String,
    notice: String,
    onNoticeClear: () -> Unit,
    onBack: () -> Unit,
    onChangeSite: () -> Unit,
    onSubmit: (String, String) -> Unit,
) {
    var username by rememberSaveable { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf(initialPassword) }
    InkPage(
        title = "登录",
        supporting = site.ifBlank { "使用这个站点的账号。" },
        action = "登录",
        actionEnabled = username.isNotBlank() && password.isNotBlank(),
        onAction = { onSubmit(username, password) },
        onBack = onBack,
        secondary = "更换站点",
        onSecondary = onChangeSite,
    ) {
        InkField(
            value = username,
            onValueChange = {
                username = it
                onNoticeClear()
            },
            label = "账号",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        )
        Spacer(Modifier.height(12.dp))
        InkField(
            value = password,
            onValueChange = {
                password = it
                onNoticeClear()
            },
            label = "密码",
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = { onSubmit(username, password) },
            ),
        )
        InkNotice(notice)
    }
}

@Composable
fun TwoFactorScreen(
    notice: String,
    onNoticeClear: () -> Unit,
    onBack: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var code by rememberSaveable { mutableStateOf("") }
    InkPage(
        title = "两步验证",
        supporting = "输入 6 位动态码，或一枚备用码。",
        action = "验证",
        actionEnabled = code.isNotBlank(),
        onAction = { onSubmit(code) },
        onBack = onBack,
    ) {
        InkField(
            value = code,
            onValueChange = {
                code = it
                onNoticeClear()
            },
            label = "验证码",
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit(code) }),
        )
        InkNotice(notice)
    }
}

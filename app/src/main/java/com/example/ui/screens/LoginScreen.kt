package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.OrganisationOption
import com.example.ui.components.TerraveStatusBarEffect
import com.example.ui.theme.ForestDeep
import com.example.ui.theme.StatusFlaggedBg
import com.example.ui.theme.StatusFlaggedBorder
import com.example.ui.theme.StatusFlaggedFg

private const val LOGIN_PREFS = "terrave_login_prefs"
private const val KEY_REMEMBER_ME = "remember_me"
private const val KEY_REMEMBERED_EMAIL = "remembered_email"

private data class LoginPalette(
    val canvasTop: Color,
    val canvasMid: Color,
    val canvasBottom: Color,
    val accent: Color,
    val wordmark: Color,
    val accentText: Color,
    val title: Color,
    val muted: Color,
    val rememberText: Color,
    val fieldBg: Color,
    val fieldBorder: Color,
    val fieldText: Color,
    val logoBadgeBg: Color,
    val logoBadgeBorder: Color,
    val errorBg: Color,
    val errorBorder: Color,
    val errorText: Color
)

private val DarkLoginPalette = LoginPalette(
    canvasTop = Color(0xFF143520),
    canvasMid = Color(0xFF0B160F),
    canvasBottom = Color(0xFF070C09),
    accent = Color(0xFF34D359),
    wordmark = Color(0xFF34D359),
    accentText = Color(0xFF06160B),
    title = Color.White,
    muted = Color(0xFF93A89A),
    rememberText = Color.White.copy(alpha = 0.85f),
    fieldBg = Color(0xFF132219),
    fieldBorder = Color(0xFF21382A),
    fieldText = Color.White,
    logoBadgeBg = Color.White,
    logoBadgeBorder = Color.Transparent,
    errorBg = Color(0xFF2D1517),
    errorBorder = Color(0xFF6B2A2E),
    errorText = Color(0xFFFFB4B4)
)

private val LightLoginPalette = LoginPalette(
    canvasTop = Color(0xFFE4F0E9),
    canvasMid = Color(0xFFF5FAF7),
    canvasBottom = Color(0xFFFFFFFF),
    accent = ForestDeep,
    wordmark = ForestDeep,
    accentText = Color.White,
    title = Color(0xFF0F1714),
    muted = Color(0xFF52615B),
    rememberText = Color(0xFF1F2D27),
    fieldBg = Color.White,
    fieldBorder = Color(0xFFCFD8D3),
    fieldText = Color(0xFF0F1714),
    logoBadgeBg = Color.White,
    logoBadgeBorder = Color(0xFFDCE5E0),
    errorBg = StatusFlaggedBg,
    errorBorder = StatusFlaggedBorder,
    errorText = StatusFlaggedFg
)

@Composable
fun LoginScreen(
    isLoading: Boolean,
    errorMessage: String?,
    fieldErrors: Map<String, String>,
    pendingOrganisations: List<OrganisationOption> = emptyList(),
    onDismissOrganisations: () -> Unit = {},
    onLogin: (String, String, String?) -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val palette = if (isDark) DarkLoginPalette else LightLoginPalette
    TerraveStatusBarEffect(darkIcons = !isDark)

    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(LOGIN_PREFS, Context.MODE_PRIVATE) }
    var rememberMe by remember { mutableStateOf(prefs.getBoolean(KEY_REMEMBER_ME, false)) }
    var email by remember {
        mutableStateOf(
            if (prefs.getBoolean(KEY_REMEMBER_ME, false)) prefs.getString(KEY_REMEMBERED_EMAIL, "").orEmpty() else ""
        )
    }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    fun submitLogin(organisationId: String? = null) {
        if (rememberMe) {
            prefs.edit()
                .putBoolean(KEY_REMEMBER_ME, true)
                .putString(KEY_REMEMBERED_EMAIL, email.trim())
                .apply()
        } else {
            prefs.edit()
                .putBoolean(KEY_REMEMBER_ME, false)
                .remove(KEY_REMEMBERED_EMAIL)
                .apply()
        }
        onLogin(email, password, organisationId)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to palette.canvasTop,
                        0.36f to palette.canvasMid,
                        0.72f to palette.canvasBottom,
                        1.0f to palette.canvasBottom
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Centered official Terrave brand mark + wordmark
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.logoBadgeBg,
                    border = if (isDark) null else BorderStroke(1.dp, palette.logoBadgeBorder),
                    modifier = Modifier.size(52.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.terrave_logo_mark),
                        contentDescription = stringResource(R.string.app_name),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 36.sp,
                        letterSpacing = (-0.5).sp
                    ),
                    color = palette.wordmark
                )
            }

            Spacer(Modifier.height(26.dp))

            Text(
                text = "Sign in to your account",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp
                ),
                color = palette.title,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Welcome back! Access your assigned areas.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.muted,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(28.dp))

            if (!errorMessage.isNullOrBlank() && fieldErrors.isEmpty() && pendingOrganisations.isEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = palette.errorBg,
                    border = BorderStroke(1.dp, palette.errorBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = palette.errorText,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.errorText,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    placeholder = {
                        Text(
                            text = "Enter your email",
                            color = palette.muted
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.Email,
                            contentDescription = null,
                            tint = palette.muted
                        )
                    },
                    isError = fieldErrors.containsKey("email"),
                    supportingText = fieldErrors["email"]?.let { err ->
                        { Text(err, color = palette.errorText) }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = palette.fieldBg,
                        unfocusedContainerColor = palette.fieldBg,
                        errorContainerColor = palette.fieldBg,
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.fieldBorder,
                        errorBorderColor = palette.errorText,
                        focusedTextColor = palette.fieldText,
                        unfocusedTextColor = palette.fieldText,
                        errorTextColor = palette.fieldText,
                        cursorColor = palette.accent
                    ),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("login_email_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    placeholder = {
                        Text(
                            text = "Enter your password",
                            color = palette.muted
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = palette.muted
                        )
                    },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                tint = palette.muted
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    isError = fieldErrors.containsKey("password"),
                    supportingText = fieldErrors["password"]?.let { err ->
                        { Text(err, color = palette.errorText) }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = palette.fieldBg,
                        unfocusedContainerColor = palette.fieldBg,
                        errorContainerColor = palette.fieldBg,
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.fieldBorder,
                        errorBorderColor = palette.errorText,
                        focusedTextColor = palette.fieldText,
                        unfocusedTextColor = palette.fieldText,
                        errorTextColor = palette.fieldText,
                        cursorColor = palette.accent
                    ),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (email.isNotBlank() && password.isNotBlank()) submitLogin() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("login_password_input")
                )
            }

            Spacer(Modifier.height(10.dp))

            // Working "Remember me" toggle (persists email across sign-outs)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { rememberMe = !rememberMe }
                    .heightIn(min = 48.dp)
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (rememberMe) palette.accent else Color.Transparent)
                        .border(
                            width = 1.5.dp,
                            color = if (rememberMe) palette.accent else palette.muted,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (rememberMe) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            tint = palette.accentText,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Remember me",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.rememberText
                )
            }

            Spacer(Modifier.height(18.dp))

            Button(
                onClick = { submitLogin() },
                enabled = email.isNotBlank() && password.isNotBlank() && !isLoading,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.accentText,
                    disabledContainerColor = palette.accent.copy(alpha = 0.42f),
                    disabledContentColor = palette.accentText.copy(alpha = 0.7f)
                ),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .testTag("login_submit_button")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = palette.accentText,
                        strokeWidth = 2.2.dp
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = stringResource(R.string.login_submit),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
    }

    if (pendingOrganisations.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = onDismissOrganisations,
            containerColor = MaterialTheme.colorScheme.background,
            title = { Text("Choose an organisation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your account belongs to multiple organisations. Pick one to continue.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    pendingOrganisations.forEach { org ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { submitLogin(org.id) }
                                .testTag("org_option_${org.slug}")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                                Text(
                                    text = org.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (org.role.isNotBlank()) {
                                    Text(
                                        text = org.role.replace("-", " ").replaceFirstChar { it.uppercase() },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismissOrganisations) { Text("Cancel") }
            }
        )
    }
}

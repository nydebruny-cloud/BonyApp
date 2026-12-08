package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.firebase.GoogleSignInButton
import com.example.domain.model.PasswordStrengthResult
import com.example.domain.model.TalatioConstants
import com.example.domain.model.TwoFactorSetupInfo
import com.example.ui.components.QrCodeBitmapImage
import com.example.ui.theme.CinzelDisplayFont
import com.example.ui.theme.TalatioColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    isLoading: Boolean,
    errorMessage: String?,
    onLogin: (email: String, password: String) -> Unit,
    onGoogleSignInSuccess: () -> Unit = {},
    onOpenRegister: () -> Unit,
    onBack: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var googleError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = TalatioColors.TextPrimary)
        }

        Image(
            painter = painterResource(id = R.drawable.logo_talatio_official),
            contentDescription = "TALATIO FILM",
            modifier = Modifier
                .size(110.dp)
                .align(Alignment.CenterHorizontally)
        )

        Text(
            text = "Connexion TALATIO",
            fontFamily = CinzelDisplayFont,
            style = MaterialTheme.typography.headlineLarge,
            color = TalatioColors.GoldPrimary,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        val combinedError = errorMessage ?: googleError
        if (combinedError != null) {
            Surface(
                color = TalatioColors.CrimsonSubtle,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, TalatioColors.CrimsonX)
            ) {
                Text(
                    text = combinedError,
                    color = TalatioColors.TextPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Adresse e-mail") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            colors = talatioFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("login_email_input")
        )

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Mot de passe") },
            singleLine = true,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = "Afficher/Masquer le mot de passe",
                        tint = TalatioColors.TextMuted
                    )
                }
            },
            colors = talatioFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("login_password_input")
        )

        Button(
            onClick = { onLogin(email, password) },
            enabled = !isLoading && email.isNotBlank() && password.isNotBlank(),
            colors = ButtonDefaults.buttonColors(
                containerColor = TalatioColors.GoldPrimary,
                contentColor = TalatioColors.Background
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("login_submit_button")
        ) {
            if (isLoading) {
                CircularProgressIndicator(color = TalatioColors.Background, modifier = Modifier.size(20.dp))
            } else {
                Text("Se connecter", fontWeight = FontWeight.Bold)
            }
        }

        GoogleSignInButton(
            onAuthSuccess = {
                googleError = null
                onGoogleSignInSuccess()
            },
            onAuthError = { msg -> googleError = msg },
            testTag = "login_google_signin_button"
        )

        TextButton(
            onClick = onOpenRegister,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("Pas encore de compte ? Créer un profil", color = TalatioColors.AmberSecondary)
        }

        // Quick pre-configured accounts
        Surface(
            color = TalatioColors.Surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Comptes pré-configurés (accès rapide)",
                    style = MaterialTheme.typography.labelLarge,
                    color = TalatioColors.GoldPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = {
                            email = TalatioConstants.DEMO_SUBSCRIBER_EMAIL
                            password = TalatioConstants.DEMO_SUBSCRIBER_PASS
                        },
                        label = { Text("Abonné actif") },
                        colors = AssistChipDefaults.assistChipColors(labelColor = TalatioColors.Success)
                    )
                    AssistChip(
                        onClick = {
                            email = TalatioConstants.DEMO_DISCOVERY_EMAIL
                            password = TalatioConstants.DEMO_DISCOVERY_PASS
                        },
                        label = { Text("Découverte") },
                        colors = AssistChipDefaults.assistChipColors(labelColor = TalatioColors.TextPrimary)
                    )
                    AssistChip(
                        onClick = {
                            email = TalatioConstants.DEMO_ADMIN_EMAIL
                            password = TalatioConstants.DEMO_ADMIN_PASS
                        },
                        label = { Text("Studio Admin") },
                        colors = AssistChipDefaults.assistChipColors(labelColor = TalatioColors.GoldPrimary)
                    )
                }
            }
        }
    }
}

@Composable
fun RegisterScreen(
    isLoading: Boolean,
    errorMessage: String?,
    passwordStrength: PasswordStrengthResult,
    onPasswordChange: (String) -> Unit,
    onRegister: (email: String, password: String, displayName: String) -> Unit,
    onBack: () -> Unit
) {
    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = TalatioColors.TextPrimary)
        }

        Text(
            text = "Créer un compte TALATIO",
            fontFamily = CinzelDisplayFont,
            style = MaterialTheme.typography.headlineLarge,
            color = TalatioColors.GoldPrimary
        )

        if (errorMessage != null) {
            Surface(
                color = TalatioColors.CrimsonSubtle,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, TalatioColors.CrimsonX)
            ) {
                Text(errorMessage, color = TalatioColors.TextPrimary, modifier = Modifier.padding(12.dp))
            }
        }

        OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it },
            label = { Text("Nom d'affichage") },
            singleLine = true,
            colors = talatioFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Adresse e-mail") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            colors = talatioFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                onPasswordChange(it)
            },
            label = { Text("Mot de passe fort (min. 12 caractères)") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            colors = talatioFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("register_password_input")
        )

        // Password Entropy Gauge
        val gaugeColor = when {
            passwordStrength.score < 0.4f -> TalatioColors.CrimsonX
            passwordStrength.score < 0.8f -> TalatioColors.AmberSecondary
            else -> TalatioColors.Success
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LinearProgressIndicator(
                progress = { passwordStrength.score },
                color = gaugeColor,
                trackColor = TalatioColors.SurfaceElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
            )
            Text(
                text = "Entropie : ${passwordStrength.label}",
                color = gaugeColor,
                style = MaterialTheme.typography.labelMedium
            )
            PolicyRuleRow("12+ caractères", passwordStrength.hasMinLength)
            PolicyRuleRow("Majuscule & minuscule", passwordStrength.hasUppercase && passwordStrength.hasLowercase)
            PolicyRuleRow("Chiffre & caractère spécial", passwordStrength.hasDigit && passwordStrength.hasSpecial)
        }

        Button(
            onClick = { onRegister(email, password, displayName) },
            enabled = !isLoading && email.isNotBlank() && passwordStrength.isValid,
            colors = ButtonDefaults.buttonColors(
                containerColor = TalatioColors.GoldPrimary,
                contentColor = TalatioColors.Background
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("register_submit_button")
        ) {
            Text("Créer mon compte sécurisé", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PolicyRuleRow(label: String, passed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (passed) Icons.Default.CheckCircle else Icons.Default.Lock,
            contentDescription = null,
            tint = if (passed) TalatioColors.Success else TalatioColors.TextMuted,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (passed) TalatioColors.Success else TalatioColors.TextMuted
        )
    }
}

@Composable
fun VerifyTwoFactorScreen(
    email: String,
    isLoading: Boolean,
    errorMessage: String?,
    onVerifyCode: (String) -> Unit,
    onBack: () -> Unit
) {
    var code by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
            .safeDrawingPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = TalatioColors.TextPrimary)
        }

        Icon(
            imageVector = Icons.Default.Security,
            contentDescription = null,
            tint = TalatioColors.GoldPrimary,
            modifier = Modifier.size(44.dp)
        )
        Text(
            text = "Vérification 2FA TOTP",
            fontFamily = CinzelDisplayFont,
            style = MaterialTheme.typography.headlineLarge,
            color = TalatioColors.GoldPrimary
        )
        Text(
            text = "Saisissez le code à 6 chiffres de votre application d'authentification ou un code de secours (XXXX-XXXX) pour $email.",
            style = MaterialTheme.typography.bodyMedium,
            color = TalatioColors.TextMuted
        )

        if (errorMessage != null) {
            Surface(
                color = TalatioColors.CrimsonSubtle,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, TalatioColors.CrimsonX)
            ) {
                Text(errorMessage, color = TalatioColors.TextPrimary, modifier = Modifier.padding(12.dp))
            }
        }

        OutlinedTextField(
            value = code,
            onValueChange = { code = it },
            label = { Text("Code TOTP ou Secours (ex. 424242 ou XXXX-XXXX)") },
            singleLine = true,
            colors = talatioFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("verify_2fa_code_input")
        )

        Button(
            onClick = { onVerifyCode(code) },
            enabled = !isLoading && code.isNotBlank(),
            colors = ButtonDefaults.buttonColors(
                containerColor = TalatioColors.GoldPrimary,
                contentColor = TalatioColors.Background
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("verify_2fa_submit_button")
        ) {
            Text("Valider le code", fontWeight = FontWeight.Bold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupTwoFactorScreen(
    setupInfo: TwoFactorSetupInfo?,
    statusMessage: String?,
    onInitSetup: () -> Unit,
    onConfirmEnable: (String) -> Unit,
    onBack: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var totpCode by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        if (setupInfo == null) onInitSetup()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = TalatioColors.TextPrimary)
        }

        Text(
            text = "Activer la 2FA TOTP",
            fontFamily = CinzelDisplayFont,
            style = MaterialTheme.typography.headlineLarge,
            color = TalatioColors.GoldPrimary
        )

        if (statusMessage != null) {
            Surface(
                color = TalatioColors.SurfaceElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, TalatioColors.GoldPrimary)
            ) {
                Text(statusMessage, color = TalatioColors.TextPrimary, modifier = Modifier.padding(12.dp))
            }
        }

        if (setupInfo != null) {
            QrCodeBitmapImage(
                content = setupInfo.otpAuthUri,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            Text(
                text = "Clé secrète : ${setupInfo.secret}",
                style = MaterialTheme.typography.labelMedium,
                color = TalatioColors.AmberSecondary
            )

            Surface(
                color = TalatioColors.Surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "8 Codes de secours à usage unique",
                            style = MaterialTheme.typography.titleSmall,
                            color = TalatioColors.TextPrimary
                        )
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(setupInfo.backupCodes.joinToString("\n")))
                            }
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copier les codes", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copier")
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        setupInfo.backupCodes.forEach { backup ->
                            Surface(
                                color = TalatioColors.SurfaceElevated,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = backup,
                                    color = TalatioColors.GoldPrimary,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = totpCode,
                onValueChange = { totpCode = it },
                label = { Text("Confirmer le code à 6 chiffres (ou 424242 en démo)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                colors = talatioFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { onConfirmEnable(totpCode) },
                enabled = totpCode.length == 6,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TalatioColors.GoldPrimary,
                    contentColor = TalatioColors.Background
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("confirm_enable_2fa_button")
            ) {
                Text("Activer la protection 2FA", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun talatioFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = TalatioColors.GoldPrimary,
    unfocusedBorderColor = TalatioColors.SurfaceBorder,
    focusedContainerColor = TalatioColors.Surface,
    unfocusedContainerColor = TalatioColors.Surface,
    focusedTextColor = TalatioColors.TextPrimary,
    unfocusedTextColor = TalatioColors.TextPrimary,
    focusedLabelColor = TalatioColors.GoldPrimary,
    unfocusedLabelColor = TalatioColors.TextMuted
)

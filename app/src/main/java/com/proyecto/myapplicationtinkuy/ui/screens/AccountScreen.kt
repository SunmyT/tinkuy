package com.proyecto.myapplicationtinkuy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile
import com.proyecto.myapplicationtinkuy.ui.components.Avatar
import com.proyecto.myapplicationtinkuy.ui.components.BlackButton
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.theme.Ink
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import com.proyecto.myapplicationtinkuy.ui.theme.TinkuyGreen

@Composable
// Muestra los datos privados de la cuenta y permite editar su nombre, ubicación y foto.
internal fun
        AccountScreen(
    go: (Screen) -> Unit,
    back: () -> Unit,
    profile: BuyerProfile,
    email: String,
    isSaving: Boolean,
    saveError: String?,
    onSave: (BuyerProfile) -> Unit,
    loadMessage: String? = null
) = Page(Screen.Account, go) {
    var draft by rememberSaveable { mutableStateOf<BuyerProfile?>(null) }
    var submitted by remember { mutableStateOf<BuyerProfile?>(null) }
    var saved by rememberSaveable { mutableStateOf(false) }
    var validationMessage by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(profile, isSaving, saveError, submitted) {
        val pending = submitted ?: return@LaunchedEffect
        if (isSaving) return@LaunchedEffect
        if (pending.name == profile.name && pending.phone == profile.phone &&
            pending.department == profile.department && pending.province == profile.province &&
            pending.district == profile.district && (pending.photoPath == null || pending.photoPath == profile.photoPath)
        ) {
            draft = null
            submitted = null
            saved = true
        } else if (saveError != null) {
            submitted = null
        }
    }

    val displayed = draft ?: profile
    val editing = draft != null
    val readOnly = !editing || isSaving || submitted != null
    val editProfile: (BuyerProfile) -> Unit = {
        draft = it
        validationMessage = null
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Header("Mi cuenta", back = back)
        Text(if (com.proyecto.myapplicationtinkuy.LocalProducerMode.current) "Modo productor" else "Modo comprador", color = Muted)
        Avatar(Modifier.size(88.dp).align(Alignment.CenterHorizontally), photoPath = displayed.photoPath)
        if (editing) com.proyecto.myapplicationtinkuy.ui.components.PhotoPickerButton(
            com.proyecto.myapplicationtinkuy.data.remote.CloudinaryPhotos.Destination.PROFILE,
            { url -> draft = draft?.copy(photoPath = url) }, enabled = !readOnly
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Datos personales", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (!editing) {
                TextButton(
                    onClick = {
                        draft = profile
                        saved = false
                        validationMessage = null
                    },
                    enabled = loadMessage == null
                ) { Text("Editar") }
            } else {
                TextButton(
                    onClick = {
                        draft = null
                        validationMessage = null
                    },
                    enabled = !isSaving && submitted == null
                ) { Text("Cancelar") }
            }
        }
        if (loadMessage != null) {
            Text(loadMessage, color = Muted)
        }
        ProfileField("Nombre completo", displayed.name, readOnly) { editProfile(displayed.copy(name = it)) }
        OutlinedTextField(
            value = email,
            onValueChange = {},
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Correo de inicio de sesión") },
            readOnly = true,
            singleLine = true
        )
        ProfileField("Teléfono", displayed.phone, readOnly, KeyboardType.Phone) {
            editProfile(displayed.copy(phone = it))
        }
        ProfileField("Departamento", displayed.department, readOnly) { editProfile(displayed.copy(department = it)) }
        ProfileField("Provincia", displayed.province, readOnly) { editProfile(displayed.copy(province = it)) }
        ProfileField("Distrito", displayed.district, readOnly) { editProfile(displayed.copy(district = it)) }

        if (editing) {
            val feedback = validationMessage ?: saveError
            if (feedback != null) Text(feedback, color = MaterialTheme.colorScheme.error)
            BlackButton(
                if (isSaving || submitted != null) "Guardando…" else "Guardar cambios",
                Modifier.fillMaxWidth(),
                enabled = !readOnly && displayed.normalized() != profile
            ) {
                val updated = displayed.normalized().copy(
                    photoPath = displayed.photoPath?.takeIf { it != profile.photoPath }
                )
                val issue = updated.validationMessage()
                if (issue == null) {
                    submitted = updated
                    onSave(updated)
                } else {
                    validationMessage = issue
                }
            }
        } else if (saved) {
            Text("Tus cambios se guardaron en este dispositivo.", color = TinkuyGreen)
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
// Muestra un campo del formulario de perfil y comunica los cambios.
private fun ProfileField(
    label: String,
    value: String,
    readOnly: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        readOnly = readOnly,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        singleLine = true
    )
}

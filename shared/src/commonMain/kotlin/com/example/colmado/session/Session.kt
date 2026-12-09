package com.example.colmado.session

import androidx.compose.runtime.compositionLocalOf
import com.example.colmado.data.SellerPermission
import com.example.colmado.data.UserRole
import com.example.colmado.db.App_user
import com.example.colmado.db.Location

/** Usuario que ha iniciado sesión y el área en la que trabaja (de venta, o de elaboración si es elaborador). */
data class Session(
    val user: App_user,
    val permissions: Set<SellerPermission>,
    val location: Location?,
) {
    val isAdmin: Boolean get() = user.role == UserRole.ADMIN.name
    /** Elaborador (v12): trabaja solo en el Área de Elaboración, en el área que eligió al entrar. */
    val isProducer: Boolean get() = user.role == UserRole.PRODUCER.name
    val firstName: String get() = user.name.trim().substringBefore(' ')

    fun can(permission: SellerPermission): Boolean = isAdmin || permission in permissions
}

/** Sesión actual (null antes de iniciar sesión). */
val LocalSession = compositionLocalOf<Session?> { null }

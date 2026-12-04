package com.example.colmado.session

import androidx.compose.runtime.compositionLocalOf
import com.example.colmado.data.SellerPermission
import com.example.colmado.data.UserRole
import com.example.colmado.db.App_user
import com.example.colmado.db.Location

/** Usuario que ha iniciado sesión y el área de venta en la que trabaja. */
data class Session(
    val user: App_user,
    val permissions: Set<SellerPermission>,
    val location: Location?,
) {
    val isAdmin: Boolean get() = user.role == UserRole.ADMIN.name
    val firstName: String get() = user.name.trim().substringBefore(' ')

    fun can(permission: SellerPermission): Boolean = isAdmin || permission in permissions
}

/** Sesión actual (null antes de iniciar sesión). */
val LocalSession = compositionLocalOf<Session?> { null }

package com.example.colmado

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.example.colmado.licensing.Dates
import com.example.colmado.licensing.LicenseAccess
import com.example.colmado.licensing.LicenseCheck
import com.example.colmado.licensing.LicenseManager
import com.example.colmado.licensing.LicenseModule
import com.example.colmado.licensing.LicenseState
import com.example.colmado.licensing.LocalLicenseAccess
import com.example.colmado.platform.rememberDeviceCode
import com.example.colmado.platform.rememberLicenseStore
import com.example.colmado.platform.todayIso
import com.example.colmado.ui.about.AboutScreen
import com.example.colmado.ui.activation.ActivationScreen
import com.example.colmado.ui.activation.ActivationStatus
import com.example.colmado.ui.activation.ClockTamperedScreen
import com.example.colmado.ui.activation.LicenseNoticeDialog
import com.example.colmado.ui.activation.ModuleNotLicensedDialog
import com.example.colmado.ui.activation.AccessDeniedDialog
import com.example.colmado.ui.login.AdminSetupScreen
import com.example.colmado.ui.login.LoginScreen
import com.example.colmado.session.LocalSession
import com.example.colmado.session.Session
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.UserException
import com.example.colmado.data.UserService
import com.example.colmado.data.rememberDatabase
import com.example.colmado.db.App_user
import com.example.colmado.db.Location
import com.example.colmado.platform.BiometricAuth
import com.example.colmado.platform.BiometricResult
import com.example.colmado.platform.rememberBiometricAuth
import com.example.colmado.ui.account.AccountActions
import com.example.colmado.ui.account.AccountDialog
import com.example.colmado.ui.account.LocalOpenUserMenu
import com.example.colmado.ui.admin.AdminHomeScreen
import com.example.colmado.ui.admin.AdminSection
import com.example.colmado.ui.admin.AuditScreen
import com.example.colmado.ui.admin.CurrenciesScreen
import com.example.colmado.ui.admin.LicenseAdminScreen
import com.example.colmado.ui.admin.LocationsScreen
import com.example.colmado.ui.admin.TaxesScreen
import com.example.colmado.ui.admin.UsersAdminScreen
import com.example.colmado.ui.admin.WarehouseConfigScreen
import com.example.colmado.ui.admin.SyncDevicesScreen
import com.example.colmado.ui.almacen.ProductsScreen
import com.example.colmado.ui.ventas.SalesScreen
import com.example.colmado.ui.ventas.ReturnsScreen
import com.example.colmado.ui.ventas.CustomersScreen
import com.example.colmado.ui.ventas.CashScreen
import com.example.colmado.ui.ventas.SalesReportsScreen
import com.example.colmado.ui.almacen.InventoryScreen
import com.example.colmado.ui.almacen.OperationsScreen
import com.example.colmado.ui.almacen.SuppliersScreen
import com.example.colmado.ui.almacen.PurchaseOrdersScreen
import com.example.colmado.ui.almacen.StockCountScreen
import com.example.colmado.ui.almacen.KardexScreen
import com.example.colmado.ui.almacen.ReportsScreen
import com.example.colmado.ui.almacen.AlertsScreen
import com.example.colmado.data.OperationKind
import com.example.colmado.ui.login.SetupChoiceScreen
import com.example.colmado.ui.login.RestoreFirstRunScreen
import com.example.colmado.ui.login.JoinBusinessScreen
import com.example.colmado.platform.rememberShopGuest
import com.example.colmado.platform.rememberShopHost
import com.example.colmado.data.SyncEngine
import com.example.colmado.ui.components.AdminIcon
import com.example.colmado.ui.components.AdminIconArt
import com.example.colmado.data.BusinessSettings
import com.example.colmado.data.CurrencyPurchaseService
import com.example.colmado.data.CurrencyService
import com.example.colmado.data.LocationService
import com.example.colmado.data.WarehouseSettings
import com.example.colmado.ui.almacen.AlmacenFeature
import com.example.colmado.ui.almacen.AlmacenGroup
import com.example.colmado.ui.almacen.AlmacenGroupScreen
import com.example.colmado.ui.almacen.AlmacenHomeScreen
import com.example.colmado.ui.components.AlmacenGroupIcon
import com.example.colmado.ui.components.VentasIconArt
import com.example.colmado.ui.modules.PlaceholderScreen
import com.example.colmado.ui.splash.SplashScreen
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.theme.ColmadoTheme
import com.example.colmado.ui.ventas.VentasFeature
import com.example.colmado.ui.ventas.VentasHomeScreen
import com.example.colmado.ui.ventas.mostrador.CurrencyPurchaseContext
import com.example.colmado.ui.ventas.mostrador.MostradorStore
import com.example.colmado.ui.ventas.mostrador.MostradorScreen
import com.example.colmado.ui.welcome.Module
import com.example.colmado.ui.welcome.WelcomeScreen
import kotlinx.coroutines.delay

const val AppVersion = "v1.1"

/** Pantallas de la app. Cada una se serializa como ruta de texto para sobrevivir a la rotación. */
sealed interface Screen {
    val route: String

    data object Welcome : Screen { override val route = "welcome" }
    data object Venta : Screen { override val route = "venta" }
    data object Almacen : Screen { override val route = "almacen" }
    data object About : Screen { override val route = "about" }
    data object Admin : Screen { override val route = "admin" }
    data class AdminPage(val section: AdminSection) : Screen { override val route = "admin/${section.name}" }
    data class VentaFeature(val feature: VentasFeature) : Screen { override val route = "venta/${feature.name}" }
    data class Group(val group: AlmacenGroup) : Screen { override val route = "group/${group.name}" }
    data class Feature(val group: AlmacenGroup, val feature: AlmacenFeature) : Screen {
        override val route = "feature/${group.name}/${feature.name}"
    }
    /** v1.1: Área de Elaboración y sus pantallas. */
    data object Elaboracion : Screen { override val route = "elab" }
    data class ElabFeature(val feature: com.example.colmado.ui.elaboracion.ElaboracionFeature) : Screen { override val route = "elab/${feature.name}" }

    companion object {
        fun fromRoute(route: String): Screen {
            val parts = route.split("/")
            return when (parts[0]) {
                "venta" -> if (parts.size > 1) VentaFeature(VentasFeature.valueOf(parts[1])) else Venta
                "almacen" -> Almacen
                "about" -> About
                "admin" -> if (parts.size > 1) AdminPage(AdminSection.valueOf(parts[1])) else Admin
                "group" -> Group(AlmacenGroup.valueOf(parts[1]))
                "feature" -> Feature(AlmacenGroup.valueOf(parts[1]), AlmacenFeature.valueOf(parts[2]))
                "elab" -> if (parts.size > 1) ElabFeature(com.example.colmado.ui.elaboracion.ElaboracionFeature.valueOf(parts[1])) else Elaboracion
                else -> Welcome
            }
        }
    }
}

private val BackStackSaver = listSaver<List<Screen>, String>(
    save = { stack -> stack.map { it.route } },
    restore = { routes -> routes.map(Screen::fromRoute) },
)

private enum class AppStage { Splash, Activation, ClockError, SetupChoice, JoinBusiness, RestoreBackup, CloudRestore, AdminSetup, Login, Main }

/** En el PC (escritorio) la app se muestra con menú lateral fijo en lugar de las pantallas del móvil. */
val LocalDesktopShell = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Cambia el área de venta de la sesión (selector de la barra superior del PC). */
val LocalChangeArea = androidx.compose.runtime.compositionLocalOf<((Location) -> Unit)?> { null }

@Composable
@Preview
fun App(desktop: Boolean = false) = CompositionLocalProvider(LocalDesktopShell provides desktop) {
    ColmadoTheme {
        val store = rememberLicenseStore()
        val deviceCode = rememberDeviceCode()
        val db = rememberDatabase()
        remember { DatabaseSeeder.ensureDefaults(db, deviceCode) }
        val users = remember { UserService(db, deviceCode) }
        val biometric = rememberBiometricAuth()
        val manager = remember { LicenseManager(store, deviceCode, ::todayIso) }
        var licenseState by remember { mutableStateOf(manager.evaluate()) }
        fun refresh() { licenseState = manager.evaluate() }

        // Sesión: se guardan los ids para sobrevivir a la rotación y se reconstruye desde la base de datos
        var sessionUserId by rememberSaveable { mutableStateOf<String?>(null) }
        var sessionLocationId by rememberSaveable { mutableStateOf<String?>(null) }
        val session = remember(sessionUserId, sessionLocationId) {
            val user = sessionUserId?.let { db.usersQueries.selectById(it).executeAsOneOrNull() }
            user?.let { Session(it, users.permissionsOf(it), sessionLocationId?.let { id -> db.locationsQueries.selectById(id).executeAsOneOrNull() }) }
        }

        fun stageFor(state: LicenseState) = when {
            state == LicenseState.NotActivated -> AppStage.Activation
            state is LicenseState.ClockTampered -> AppStage.ClockError
            !users.hasAdmin() -> AppStage.SetupChoice
            session == null -> AppStage.Login
            else -> AppStage.Main
        }

        fun startSession(user: App_user, location: Location?) {
            users.audit(user.id, "LOGIN", location?.name)
            sessionUserId = user.id
            sessionLocationId = location?.id
        }

        // Splash → activación / aviso de reloj → (1.ª vez) administrador → inicio de sesión → app
        var stage by rememberSaveable { mutableStateOf(AppStage.Splash) }
        // Nunca se entra en la app sin licencia ni sesión (p. ej. si Android recrea la actividad)
        LaunchedEffect(stage, licenseState, session) {
            if (stage == AppStage.Main && stageFor(licenseState) != AppStage.Main) stage = stageFor(licenseState)
        }

        CompositionLocalProvider(
            LocalLicenseAccess provides LicenseAccess(licenseState),
            LocalSession provides session,
        ) {
            Crossfade(stage, animationSpec = tween(450)) { current ->
                when (current) {
                    AppStage.Splash -> SplashScreen(version = AppVersion, onFinished = { refresh(); stage = stageFor(licenseState) })
                    AppStage.Activation -> ActivationFlow(
                        manager = manager,
                        onActivated = { refresh(); stage = stageFor(licenseState) },
                        // Desde una renovación (ya había licencia) se puede volver sin cargar nada
                        onCancel = if (licenseState != LicenseState.NotActivated) ({ stage = stageFor(licenseState) }) else null,
                    )
                    AppStage.ClockError -> ClockTamperedScreen(
                        state = licenseState as? LicenseState.ClockTampered,
                        onRetry = { refresh(); stage = stageFor(licenseState) },
                    )
                    AppStage.SetupChoice -> SetupChoiceScreen(
                        businessName = LicenseAccess(licenseState).license?.business,
                        onImport = { stage = AppStage.JoinBusiness },
                        onFromScratch = { stage = AppStage.AdminSetup },
                        onRestore = { stage = AppStage.RestoreBackup },
                    )
                    AppStage.RestoreBackup -> RestoreFirstRunScreen(onBack = { stage = AppStage.SetupChoice }, onCloud = { stage = AppStage.CloudRestore })
                    AppStage.CloudRestore -> com.example.colmado.ui.login.CloudRestoreScreen(
                        db = db,
                        // Ya están los usuarios del negocio: se entra con el PIN
                        onRestored = { refresh(); stage = stageFor(licenseState) },
                        onBack = { stage = AppStage.RestoreBackup },
                    )
                    AppStage.JoinBusiness -> JoinBusinessScreen(
                        guest = rememberShopGuest(),
                        // Ya hay usuarios (los del dueño): la vendedora entra con su PIN
                        onJoined = { refresh(); stage = stageFor(licenseState) },
                        onBack = { stage = AppStage.SetupChoice },
                    )
                    AppStage.AdminSetup -> AdminSetupScreen(
                        businessName = LicenseAccess(licenseState).license?.business,
                        onCreate = { name, pin ->
                            try {
                                val id = users.createAdmin(name, pin)
                                users.audit(id, "ADMIN_CREATED", name)
                                // Entra directamente como administrador
                                val admin = db.usersQueries.selectById(id).executeAsOne()
                                val areas = users.salesAreasOf(admin)
                                if (areas.size == 1) { startSession(admin, areas.single()); stage = AppStage.Main } else stage = AppStage.Login
                                null
                            } catch (e: UserException) {
                                e.message
                            }
                        },
                    )
                    AppStage.Login -> LoginScreen(
                        users = remember { users.loginList() },
                        verify = { user, pin -> users.login(user.id, pin).also { if (it == null) users.audit(user.id, "LOGIN_FAILED") } },
                        areasOf = users::salesAreasOf,
                        onLoggedIn = { user, location -> startSession(user, location); stage = AppStage.Main },
                        biometric = biometric,
                        shopLink = rememberShopGuest()?.takeIf { it.isShopGuestDevice }?.let { g -> { com.example.colmado.ui.components.ShopLinkCard(g) } },
                    )
                    AppStage.Main -> if (session != null) {
                        com.example.colmado.ui.admin.CloudAutoSync(db, session)
                        AppNavigation(
                            session = session,
                            users = users,
                            biometric = biometric,
                            onChangeArea = { area ->
                                users.audit(session.user.id, "AREA_CHANGED", area.name)
                                sessionLocationId = area.id
                            },
                            onLoadLicense = { stage = AppStage.Activation },
                            onLogout = {
                                users.audit(session.user.id, "LOGOUT")
                                sessionUserId = null
                                sessionLocationId = null
                                stage = AppStage.Login
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivationFlow(manager: LicenseManager, onActivated: () -> Unit, onCancel: (() -> Unit)?) {
    var status by remember { mutableStateOf<ActivationStatus>(ActivationStatus.Idle) }
    var pending by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pending) {
        val text = pending ?: return@LaunchedEffect
        status = ActivationStatus.Checking
        delay(500)
        // activate() guarda la licencia antes de devolver: cerrar la app ahora ya no pierde la activación
        status = when (val check = manager.activate(text)) {
            is LicenseCheck.Valid -> ActivationStatus.Success(check.license.business, check.license.expiresOn)
            is LicenseCheck.Expired -> ActivationStatus.Failed(
                "Esta licencia venció el ${Dates.format(check.license.expiresOn)}. Solicita una renovación."
            )
            is LicenseCheck.WrongDevice -> ActivationStatus.Failed(
                "Esta licencia es para otro dispositivo (${check.license.deviceCode}). Pide una licencia para el código de este dispositivo."
            )
            LicenseCheck.BadSignature -> ActivationStatus.Failed("La licencia no es auténtica o ha sido modificada.")
            LicenseCheck.InvalidFormat -> ActivationStatus.Failed("El contenido no es una licencia de Colmado.")
        }
        pending = null
    }
    // Efecto aparte: limpiar `pending` arriba cancela su corrutina, así que la entrada a la app va aquí
    LaunchedEffect(status) {
        if (status is ActivationStatus.Success) {
            delay(2200)
            onActivated()
        }
    }
    ActivationScreen(
        status = status,
        onLicense = { pending = it },
        onDismissStatus = { status = ActivationStatus.Idle },
        onCancel = onCancel,
    )
}

@Composable
private fun AppNavigation(
    session: Session,
    users: UserService,
    biometric: BiometricAuth,
    onChangeArea: (Location) -> Unit,
    onLoadLicense: () -> Unit,
    onLogout: () -> Unit,
) {
    var showAccount by remember { mutableStateOf(false) }
    // Si eliminan el área en la que se trabaja, se pasa a otra de las suyas
    val dataVersion = com.example.colmado.data.rememberDataVersion()
    LaunchedEffect(dataVersion) {
        val current = session.location ?: return@LaunchedEffect
        val areas = users.salesAreasOf(session.user)
        if (areas.none { it.id == current.id }) areas.firstOrNull()?.let(onChangeArea)
    }
    CompositionLocalProvider(LocalOpenUserMenu provides { showAccount = true }, LocalChangeArea provides onChangeArea) {
        AppScreens(session, users, onLoadLicense, onLogout)
    }
    if (showAccount) {
        // La huella solo existe para el administrador
        var biometricEnabled by remember { mutableStateOf(biometric.enabledUserId() == session.user.id) }
        AccountDialog(
            session = session,
            actions = AccountActions(
                biometricAvailable = session.isAdmin && biometric.available,
                biometricEnabled = session.isAdmin && biometricEnabled,
                salesAreas = remember(session.user.id, dataVersion) { users.salesAreasOf(session.user) },
                onEnableBiometric = { pin, done ->
                    when {
                        !session.isAdmin -> done("La huella solo está disponible para el administrador")
                        users.login(session.user.id, pin) == null -> done("El PIN no es correcto")
                        else -> biometric.enable(session.user.id) { result ->
                            when (result) {
                                is BiometricResult.Success -> {
                                    users.audit(session.user.id, "BIOMETRIC_ENABLED")
                                    biometricEnabled = true
                                    done(null)
                                }
                                BiometricResult.Cancelled -> done("Activación cancelada")
                                is BiometricResult.Error -> done(result.message)
                                BiometricResult.Invalidated -> done("Vuelve a intentarlo")
                            }
                        }
                    }
                },
                onDisableBiometric = {
                    biometric.disable()
                    users.audit(session.user.id, "BIOMETRIC_DISABLED")
                    biometricEnabled = false
                },
                onChangePin = { current, new -> users.changeOwnPin(session.user.id, current, new) },
                onChangeArea = onChangeArea,
                onLogout = { showAccount = false; onLogout() },
            ),
            onDismiss = { showAccount = false },
        )
    }
}

@Composable
private fun AppScreens(session: Session, users: UserService, onLoadLicense: () -> Unit, onLogout: () -> Unit) {
    val db = rememberDatabase()
    val deviceCode = rememberDeviceCode()
    val currencies = remember { CurrencyService(db, deviceCode) }
    val settings = remember { BusinessSettings(db, deviceCode) }
    val locations = remember { LocationService(db, deviceCode) }
    val purchases = remember { CurrencyPurchaseService(db, currencies, deviceCode) }
    val warehouse = remember { WarehouseSettings(db, deviceCode) }
    val access = LocalLicenseAccess.current
    // El administrador empieza en la bienvenida (elige módulo); el vendedor, directamente en Ventas;
    // el elaborador, en Elaboración
    val root: Screen = if (session.isAdmin) Screen.Welcome else if (session.isProducer) Screen.Elaboracion else Screen.Venta
    var stack by rememberSaveable(session.user.id, stateSaver = BackStackSaver) { mutableStateOf(listOf(root)) }
    var blockedModule by remember { mutableStateOf<LicenseModule?>(null) }
    var deniedMessage by remember { mutableStateOf<String?>(null) }
    // Aviso de vencimiento próximo o de licencia vencida: una vez por sesión
    var noticeShown by rememberSaveable(session.user.id) { mutableStateOf(false) }

    fun push(screen: Screen) { stack = stack + screen }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }

    /** Abre un módulo si la licencia lo incluye y el usuario tiene acceso. */
    fun openModule(module: LicenseModule, fromWelcome: Boolean) {
        if (!access.allows(module)) { blockedModule = module; return }
        val allowed = session.isAdmin || when (module) {
            LicenseModule.Venta -> !session.isProducer
            LicenseModule.Elaboracion -> session.isProducer
            else -> false
        }
        if (!allowed) {
            deniedMessage = "No tienes acceso al módulo ${module.label}."
            return
        }
        val target = when (module) {
            LicenseModule.Venta -> Screen.Venta
            LicenseModule.Almacen -> Screen.Almacen
            LicenseModule.Elaboracion -> Screen.Elaboracion
            LicenseModule.Personal -> Screen.AdminPage(AdminSection.Staff)
        }
        // Entre módulos no se apilan pantallas: "Bienvenida → módulo"
        if (fromWelcome) push(target) else stack = listOf(Screen.Welcome, target)
    }

    fun openVentasFeature(feature: VentasFeature) {
        push(Screen.VentaFeature(feature)) // toda el Área de Venta es para todos los usuarios
    }

    PlatformBackHandler(enabled = stack.size > 1) { pop() }

    val screenContent: @Composable () -> Unit = {
    // PC: el inicio es el resumen del día (los módulos ya están en el menú lateral)
    if (LocalDesktopShell.current && !session.isProducer && (stack.last() == Screen.Welcome || stack.last() == Screen.Venta)) {
        val almacen = session.isAdmin && access.allows(LicenseModule.Almacen)
        fun venta(f: VentasFeature): () -> Unit = { stack = listOf(root, Screen.VentaFeature(f)) }
        fun alm(g: AlmacenGroup, f: AlmacenFeature): (() -> Unit)? = if (almacen) ({ stack = listOf(root, Screen.Feature(g, f)) }) else null
        com.example.colmado.ui.desktop.DesktopHome(
            session, db, deviceCode,
            com.example.colmado.ui.desktop.DesktopHomeActions(
                mostrador = venta(VentasFeature.Mostrador),
                sales = venta(VentasFeature.VentasRealizadas),
                cash = venta(VentasFeature.CierresCaja),
                customers = venta(VentasFeature.Clientes),
                reports = venta(VentasFeature.Reportes),
                entries = alm(AlmacenGroup.Operaciones, AlmacenFeature.Entradas),
                transfers = alm(AlmacenGroup.Operaciones, AlmacenFeature.Transferencias),
                alerts = alm(AlmacenGroup.Analisis, AlmacenFeature.Alertas),
                activity = if (session.isAdmin) ({ stack = listOf(root, Screen.AdminPage(AdminSection.Audit)) }) else venta(VentasFeature.VentasRealizadas),
            ),
        )
    } else
    when (val screen = stack.last()) {
        Screen.Welcome -> WelcomeScreen(
            showAdmin = session.isAdmin,
            // Elaboración se ve si la licencia la incluye (es un módulo que se vende aparte)
            showElaboracion = session.isAdmin && access.license?.modules?.contains(LicenseModule.Elaboracion) == true,
            onModuleSelected = {
                when (it) {
                    Module.Administracion -> if (session.isAdmin) push(Screen.Admin) else deniedMessage = "Administración es solo para el administrador."
                    Module.Venta -> openModule(LicenseModule.Venta, fromWelcome = true)
                    Module.Almacen -> openModule(LicenseModule.Almacen, fromWelcome = true)
                    Module.Elaboracion -> openModule(LicenseModule.Elaboracion, fromWelcome = true)
                }
            },
        )
        Screen.Venta -> VentasHomeScreen(
            userName = session.firstName,
            showAlmacen = session.isAdmin,
            onOpenFeature = ::openVentasFeature,
            onOpenAlmacen = { openModule(LicenseModule.Almacen, fromWelcome = false) },
            onAbout = { push(Screen.About) },
            onLogout = onLogout,
            shopLink = rememberShopGuest()?.takeIf { it.isShopGuestDevice || !session.isAdmin }?.let { g -> { com.example.colmado.ui.components.ShopLinkCard(g) } },
        )
        // El elaborador no entra en el Área de Venta
        is Screen.VentaFeature -> if (session.isProducer) {
            LaunchedEffect(Unit) { stack = listOf(root) }
        } else when (screen.feature) {
            VentasFeature.MercanciaRecibida -> com.example.colmado.ui.ventas.ShiftGoodsScreen(session, db, deviceCode, onBack = ::pop)
            VentasFeature.VentasRealizadas -> SalesScreen(session, db, deviceCode, onBack = ::pop)
            VentasFeature.HistorialProducto -> com.example.colmado.ui.ventas.ProductHistoryScreen(session, db, deviceCode, onBack = ::pop)
            VentasFeature.Devoluciones -> ReturnsScreen(session, db, deviceCode, onBack = ::pop)
            VentasFeature.Clientes -> CustomersScreen(session, db, deviceCode, onBack = ::pop)
            VentasFeature.CierresCaja -> CashScreen(session, db, deviceCode, onBack = ::pop)
            VentasFeature.Reportes -> SalesReportsScreen(session, db, deviceCode, onBack = ::pop)
            VentasFeature.Mostrador -> {
                // El vendedor trabaja en el área que eligió; el administrador, en la primera área de venta
                val area = remember(session.location?.id) {
                    session.location ?: locations.all().firstOrNull { it.kind == "SALES_AREA" }
                }
                val purchaseContext = remember(area?.id) { area?.let { CurrencyPurchaseContext(purchases, it.id, currencies.base()?.code ?: "") } }
                val store = remember(area?.id) { area?.let { MostradorStore(db, deviceCode, it.id, it.name) } }
                MostradorScreen(
                    onBack = ::pop, purchases = purchaseContext, store = store, userId = session.user.id,
                    shopLink = rememberShopGuest()?.takeIf { it.isShopGuestDevice || !session.isAdmin },
                )
            }
            else -> PlaceholderScreen(
                title = screen.feature.title,
                accent = ColmadoColors.Blue,
                message = "Pendiente de maquetar: ${screen.feature.title}.",
                onBack = ::pop,
            ) { VentasIconArt(screen.feature.icon, it) }
        }
        // Elaboración: el administrador y el elaborador, con el módulo en la licencia
        Screen.Elaboracion, is Screen.ElabFeature -> if (!(session.isAdmin || session.isProducer) || !access.allows(LicenseModule.Elaboracion)) {
            if (session.isProducer) com.example.colmado.ui.modules.PlaceholderScreen(
                title = "Elaboración", accent = com.example.colmado.ui.elaboracion.ElabGreen,
                message = "La licencia de este negocio no incluye el módulo Elaboración. Avisa al administrador.",
                onBack = onLogout,
            ) { com.example.colmado.ui.elaboracion.ElaboracionIllustration(it) }
            else LaunchedEffect(Unit) { stack = listOf(root) }
        } else if (screen is Screen.ElabFeature) {
            if (screen.feature.adminOnly && !session.isAdmin) LaunchedEffect(Unit) { stack = listOf(root) }
            else com.example.colmado.ui.elaboracion.ElaboracionFeatureScreen(screen.feature, session, db, deviceCode, onBack = ::pop)
        } else {
            com.example.colmado.ui.elaboracion.ElaboracionHome(
                session, db, deviceCode,
                onOpen = { push(Screen.ElabFeature(it)) },
                onGoToSalidas = if (session.isAdmin && access.allows(LicenseModule.Almacen)) ({ push(Screen.Feature(AlmacenGroup.Operaciones, AlmacenFeature.Salidas)) }) else null,
                onBack = ::pop,
                asRoot = session.isProducer,
                onAbout = { push(Screen.About) },
                onLogout = onLogout,
                shopLink = rememberShopGuest()?.takeIf { session.isProducer }?.let { g -> { com.example.colmado.ui.components.ShopLinkCard(g) } },
            )
        }
        // Almacén y sus pantallas: solo el administrador (doble comprobación por si se restaura la pila)
        Screen.Almacen, is Screen.Group, is Screen.Feature -> if (!session.isAdmin) {
            LaunchedEffect(Unit) { stack = listOf(root) }
        } else when (screen) {
            Screen.Almacen -> AlmacenHomeScreen(
                userName = session.firstName,
                onOpenVenta = { openModule(LicenseModule.Venta, fromWelcome = false) },
                onOpenGroup = { push(Screen.Group(it)) },
                onAbout = { push(Screen.About) },
                onLogout = onLogout,
            )
            is Screen.Group -> AlmacenGroupScreen(
                group = screen.group,
                onBack = ::pop,
                onOpenFeature = { push(Screen.Feature(screen.group, it)) },
            )
            is Screen.Feature -> when (screen.feature) {
                AlmacenFeature.Productos -> ProductsScreen(session, db, deviceCode, onBack = ::pop)
                AlmacenFeature.Inventario -> InventoryScreen(db, deviceCode, onBack = ::pop)
                AlmacenFeature.Entradas -> OperationsScreen(OperationKind.Entradas, session, db, deviceCode, onBack = ::pop)
                AlmacenFeature.Salidas -> OperationsScreen(OperationKind.Salidas, session, db, deviceCode, onBack = ::pop)
                AlmacenFeature.Transferencias -> OperationsScreen(OperationKind.Transferencias, session, db, deviceCode, onBack = ::pop)
                AlmacenFeature.Proveedores -> SuppliersScreen(session, db, deviceCode, onBack = ::pop)
                AlmacenFeature.OrdenesCompra -> PurchaseOrdersScreen(session, db, deviceCode, onBack = ::pop)
                AlmacenFeature.ConteoFisico -> StockCountScreen(session, db, deviceCode, onBack = ::pop)
                AlmacenFeature.Auditoria -> KardexScreen(db, deviceCode, onBack = ::pop)
                AlmacenFeature.Reportes -> ReportsScreen(db, deviceCode, onBack = ::pop)
                AlmacenFeature.Alertas -> AlertsScreen(db, deviceCode, onBack = ::pop, userId = session.user.id) { f ->
                    push(Screen.Feature(AlmacenGroup.entries.first { f in it.features }, f))
                }
                else -> PlaceholderScreen(
                    title = screen.feature.title,
                    accent = ColmadoColors.Orange,
                    message = "Pendiente de maquetar: ${screen.feature.title}.",
                    onBack = ::pop,
                ) { AlmacenGroupIcon(screen.feature.icon, it) }
            }
            else -> Unit
        }
        Screen.About -> AboutScreen(version = AppVersion, onBack = ::pop)
        // Administración: solo el administrador (doble comprobación por si se restaura la pila)
        Screen.Admin, is Screen.AdminPage -> if (!session.isAdmin) {
            LaunchedEffect(Unit) { stack = listOf(root) }
        } else if (screen is Screen.AdminPage) {
            when (screen.section) {
                AdminSection.Users -> UsersAdminScreen(
                    session, users, remember { users.salesAreasOf(session.user) }, onBack = ::pop,
                    // Elaboradores: solo si la licencia incluye Elaboración
                    productionAreas = remember { if (access.license?.modules?.contains(LicenseModule.Elaboracion) == true) locations.all().filter { it.kind == "PRODUCTION" && it.active == 1L } else emptyList() },
                    producersEnabled = access.license?.modules?.contains(LicenseModule.Elaboracion) == true,
                )
                AdminSection.Sync -> {
                    val shopGuest = rememberShopGuest()
                    SyncDevicesScreen(
                        remember { SyncEngine(db, deviceCode) }, rememberShopHost(),
                        guest = shopGuest?.takeIf { it.isShopGuestDevice },
                        linkToShop = shopGuest?.takeIf { !it.isShopGuestDevice }?.let { g -> { g.scanAndConnect() } },
                        onBack = ::pop,
                    )
                }
                AdminSection.Currencies -> CurrenciesScreen(session, currencies, onBack = ::pop)
                AdminSection.Taxes -> TaxesScreen(session, settings, onBack = ::pop)
                AdminSection.Locations -> LocationsScreen(session, locations, onBack = ::pop)
                AdminSection.License -> LicenseAdminScreen(onLoadLicense = onLoadLicense, onBack = ::pop)
                AdminSection.Audit -> AuditScreen(db, onBack = ::pop)
                AdminSection.WarehouseConfig -> WarehouseConfigScreen(session, warehouse, onBack = ::pop)
                AdminSection.Backup -> com.example.colmado.ui.admin.BackupScreen(session, users, db, onBack = ::pop)
                AdminSection.Staff -> if (LocalLicenseAccess.current.license?.modules?.contains(LicenseModule.Personal) == true) com.example.colmado.ui.admin.StaffScreen(session, db, deviceCode, onBack = ::pop)
                    else LicenseAdminScreen(onLoadLicense = onLoadLicense, onBack = ::pop)
                AdminSection.Reset -> com.example.colmado.ui.admin.ResetScreen(session, users, onBack = ::pop)
            }
        } else {
            AdminHomeScreen(
                userName = session.firstName,
                onOpen = { push(Screen.AdminPage(it)) },
                onAbout = { push(Screen.About) },
                onLogout = onLogout,
            )
        }
    }
    }

    if (LocalDesktopShell.current) {
        // PC: menú lateral fijo con todas las secciones y barra superior
        val current = stack.last()
        fun go(target: Screen) { stack = listOf(root, target) }
        val sections = buildList {
            if (access.allows(LicenseModule.Venta) && !session.isProducer) add(
                com.example.colmado.ui.desktop.DesktopNavSection("Área de Venta",
                    VentasFeature.entries.map { f ->
                        com.example.colmado.ui.desktop.DesktopNavItem(
                            "venta/${f.name}", f.title, com.example.colmado.ui.desktop.desktopIcon(f), highlight = f == VentasFeature.Mostrador,
                        ) { go(Screen.VentaFeature(f)) }
                    })
            )
            if (session.isAdmin && access.allows(LicenseModule.Almacen)) add(
                com.example.colmado.ui.desktop.DesktopNavSection("Almacén",
                    AlmacenGroup.entries.flatMap { g ->
                        g.features.map { f ->
                            com.example.colmado.ui.desktop.DesktopNavItem(
                                "alm/${f.name}", f.title, com.example.colmado.ui.desktop.desktopIcon(f), highlight = f == AlmacenFeature.Inventario,
                            ) { go(Screen.Feature(g, f)) }
                        }
                    })
            )
            if ((session.isAdmin || session.isProducer) && access.license?.modules?.contains(LicenseModule.Elaboracion) == true) add(
                com.example.colmado.ui.desktop.DesktopNavSection("Elaboración",
                    listOf(com.example.colmado.ui.desktop.DesktopNavItem("elab", "Inicio de elaboración", com.example.colmado.ui.desktop.DIcon.Store) { go(Screen.Elaboracion) }) +
                        com.example.colmado.ui.elaboracion.ElaboracionFeature.entries.filter { session.isAdmin || !it.adminOnly }.map { f ->
                            com.example.colmado.ui.desktop.DesktopNavItem("elab/${f.name}", f.title, f.icon, highlight = f == com.example.colmado.ui.elaboracion.ElaboracionFeature.Producir) { go(Screen.ElabFeature(f)) }
                        })
            )
            if (session.isAdmin) add(
                com.example.colmado.ui.desktop.DesktopNavSection("Administración",
                    AdminSection.entries.filter { it != AdminSection.Staff || access.license?.modules?.contains(LicenseModule.Personal) == true }.map { s ->
                        com.example.colmado.ui.desktop.DesktopNavItem("admin/${s.name}", s.title, com.example.colmado.ui.desktop.desktopIcon(s)) { go(Screen.AdminPage(s)) }
                    })
            )
        }
        val (activeKey, title) = when (current) {
            is Screen.VentaFeature -> "venta/${current.feature.name}" to current.feature.title
            is Screen.Feature -> "alm/${current.feature.name}" to current.feature.title
            is Screen.Group -> null to current.group.title
            is Screen.AdminPage -> "admin/${current.section.name}" to current.section.title
            Screen.Elaboracion -> "elab" to (if (session.isProducer) "Inicio" else "Elaboración")
            is Screen.ElabFeature -> "elab/${current.feature.name}" to current.feature.title
            Screen.About -> null to "Acerca de Colmado"
            else -> "inicio" to "Inicio"
        }
        val host = rememberShopHost()
        val shop = if (session.isAdmin && host != null) com.example.colmado.ui.desktop.DesktopShopStatus(
            open = host.state.value.status is com.example.colmado.platform.ShopHostStatus.Open,
            text = when (val st = host.state.value.status) {
                is com.example.colmado.platform.ShopHostStatus.Open -> {
                    // Móviles que han hablado con la tienda en el último minuto
                    val now = com.example.colmado.data.nowMillis()
                    val n = host.state.value.contacts.count { now - it.value < 60_000 }
                    "Tienda abierta · " + when (n) { 0 -> "ningún móvil conectado"; 1 -> "1 móvil conectado"; else -> "$n móviles conectados" }
                }
                com.example.colmado.platform.ShopHostStatus.Starting -> "Abriendo la tienda…"
                is com.example.colmado.platform.ShopHostStatus.Failed -> "Tienda sin abrir: " + st.message.take(40)
                else -> "Tienda cerrada · toca para abrirla"
            },
            onClick = { go(Screen.AdminPage(AdminSection.Sync)) },
        ) else null
        val openAccount = com.example.colmado.ui.account.LocalOpenUserMenu.current
        // Avisos de la campana: se recalculan al llegar datos de otros equipos y cada minuto
        val dataVersion = com.example.colmado.data.rememberDataVersion()
        var noticeTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(60_000); noticeTick++ } }
        val notices = remember(dataVersion, noticeTick, session.location?.id, stack.size) {
            com.example.colmado.ui.desktop.businessAlerts(db, deviceCode, session).map { a ->
                com.example.colmado.ui.desktop.DesktopNotice(a.icon, a.color, a.title, a.detail) {
                    if (a.toRequests) go(Screen.ElabFeature(com.example.colmado.ui.elaboracion.ElaboracionFeature.Pedidos))
                    else if (a.toAlerts) go(Screen.Feature(AlmacenGroup.Analisis, AlmacenFeature.Alertas)) else go(Screen.VentaFeature(VentasFeature.CierresCaja))
                }
            }
        }
        com.example.colmado.ui.desktop.DesktopShell(
            title = title,
            activeKey = activeKey,
            sections = sections,
            userName = session.user.name,
            userRole = com.example.colmado.data.roleLabel(session.user.role),
            area = session.location,
            areas = remember(session.user.id, dataVersion) { users.salesAreasOf(session.user) },
            onChangeArea = LocalChangeArea.current,
            shop = shop,
            notices = notices,
            onHome = { stack = listOf(root) },
            onAccount = { openAccount?.invoke() },
            onAbout = { push(Screen.About) },
            onLogout = onLogout,
        ) { screenContent() }
    } else screenContent()

    blockedModule?.let { ModuleNotLicensedDialog(it, onDismiss = { blockedModule = null }) }
    deniedMessage?.let { AccessDeniedDialog(it, onDismiss = { deniedMessage = null }) }

    val state = access.state
    val needsNotice = state is LicenseState.Expired || (state is LicenseState.Active && state.expiringSoon)
    if (session.isAdmin && needsNotice && !noticeShown) {
        LicenseNoticeDialog(
            state = state!!,
            onRenew = { noticeShown = true; onLoadLicense() },
            onDismiss = { noticeShown = true },
        )
    }
}

package com.example.colmado.licensing

/**
 * Clave pública con la que la app verifica las licencias (X.509, Base64).
 * Su pareja privada solo existe en el equipo donde se ejecuta "Colmado Licencias".
 * Generada con `licenciasApp --init-keys`. Si cambia, las licencias anteriores dejan de valer.
 */
object LicensePublicKey {
    const val VALUE = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAELOz9Bh0Y5/nEw4gwtzWlT25JMQJfxh4IrMx5sBhliFS42jgNbaqzNRc4FuUdLevGMc45gw8gYNEDWUvNgsDoNg=="
}

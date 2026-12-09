package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase

/** Un producto del catálogo del mercado cubano: solo nombre, categoría, unidad y dibujo (sin precio ni costo). */
data class MarketItem(val name: String, val category: String, val unit: String, val shape: String, val color: String)

/**
 * Productos que más se venden hoy en las mipymes y bodegas privadas de Cuba, para no tener que
 * crearlos uno a uno. Se cargan sin precio ni costo: el costo llega con la primera entrada y el
 * precio lo pone la dueña (el Mostrador no vende un producto sin precio).
 */
object CubanMarket {
    private fun MutableList<MarketItem>.add(category: String, unit: String, shape: String, color: String, vararg names: String) =
        names.forEach { add(MarketItem(it, category, unit, shape, color)) }

    val items: List<MarketItem> = buildList {
        // ---------------------------------------------------------------- Bebidas
        add("Bebidas", "Unidad", "Can", "D32F2F", "Refresco Cola Ciego Montero lata 355 ml", "TuKola lata 355 ml", "Coca-Cola lata 355 ml", "Pepsi lata 355 ml")
        add("Bebidas", "Unidad", "Can", "FB8C00", "Refresco Naranja Ciego Montero lata 355 ml", "Fanta Naranja lata 355 ml")
        add("Bebidas", "Unidad", "Can", "7CB342", "Refresco Limón Ciego Montero lata 355 ml", "Cachito lata 355 ml", "Sprite lata 355 ml")
        add("Bebidas", "Unidad", "Can", "EC407A", "Refresco Toronja Ciego Montero lata 355 ml")
        add("Bebidas", "Unidad", "Can", "6D4C41", "Malta Bucanero lata 355 ml", "Malta Guajira lata 355 ml")
        add("Bebidas", "Unidad", "Bottle", "D32F2F", "Refresco de cola 1,5 L", "Refresco de cola 2 L")
        add("Bebidas", "Unidad", "Bottle", "29B6F6", "Agua Ciego Montero 500 ml", "Agua Ciego Montero 1,5 L", "Agua natural 5 L")
        add("Bebidas", "Unidad", "Carton", "FFA000", "Jugo de mango 1 L", "Jugo de naranja 1 L", "Jugo de guayaba 1 L", "Néctar de melocotón 1 L")
        add("Bebidas", "Unidad", "Can", "1E88E5", "Bebida energizante Red Bull 250 ml", "Bebida energizante lata 500 ml")
        add("Bebidas", "Unidad", "Bag", "5D4037", "Café Cubita 250 g", "Café Serrano 250 g", "Café Hola 115 g", "Café molido 1 kg")
        add("Bebidas", "Unidad", "Jar", "8D6E63", "Café instantáneo 200 g", "Chocolate en polvo 400 g")
        // ---------------------------------------------------------------- Bebidas alcohólicas
        add("Bebidas alcohólicas", "Unidad", "Can", "FFB300", "Cerveza Cristal lata 355 ml", "Cerveza Bucanero lata 355 ml", "Cerveza Bucanero Max lata 355 ml",
            "Cerveza Mayabe lata 355 ml", "Cerveza Parranda lata 355 ml", "Cerveza Heineken lata 330 ml", "Cerveza Presidente lata 355 ml")
        add("Bebidas alcohólicas", "Unidad", "Bottle", "8D6E63", "Ron Havana Club Añejo Blanco 700 ml", "Ron Havana Club Añejo 3 Años 700 ml",
            "Ron Havana Club Añejo Especial 700 ml", "Ron Santiago Añejo 700 ml", "Ron Mulata Añejo Blanco 700 ml", "Ron Varadero Añejo 700 ml",
            "Ron Caney Añejo Blanco 700 ml")
        add("Bebidas alcohólicas", "Unidad", "Bottle", "880E4F", "Vino tinto 750 ml", "Vino blanco 750 ml")
        // ---------------------------------------------------------------- Cigarros
        add("Cigarros y tabacos", "Paquete", "Carton", "1565C0", "Cigarros Popular", "Cigarros Criollos", "Cigarros H. Upmann", "Cigarros Hollywood")
        // ---------------------------------------------------------------- Cárnicos y embutidos
        add("Cárnicos", "Libra", "Bag", "F4A261", "Muslos de pollo", "Pechuga de pollo", "Pollo entero", "Alitas de pollo")
        add("Cárnicos", "Libra", "Bag", "E76F51", "Picadillo de pollo", "Picadillo de res", "Carne de cerdo", "Masa de cerdo", "Bistec de cerdo", "Costilla de cerdo")
        add("Cárnicos", "Unidad", "Bag", "E76F51", "Muslos de pollo (caja 15 kg)", "Hamburguesas de pollo (paquete)")
        add("Cárnicos", "Libra", "Bag", "64B5F6", "Filete de pescado", "Camarón")
        add("Embutidos", "Libra", "Bar", "F48FB1", "Jamón de pierna", "Jamón ahumado", "Mortadella", "Chorizo")
        add("Embutidos", "Paquete", "Bag", "EF9A9A", "Salchichas de pollo (paquete)", "Perritos (paquete)", "Tocino (paquete)")
        // ---------------------------------------------------------------- Granos y básicos
        add("Granos", "Libra", "Bag", "43A047", "Arroz", "Frijoles negros", "Frijoles colorados", "Chícharos", "Lentejas", "Garbanzos")
        add("Alimentos", "Libra", "Bag", "ECEFF1", "Azúcar blanca", "Azúcar morena", "Harina de trigo", "Sal")
        add("Alimentos", "Unidad", "Bag", "F6E7CF", "Leche en polvo 1 kg", "Leche en polvo 400 g", "Avena 500 g", "Maicena 400 g")
        add("Pastas", "Unidad", "Bag", "FFCA28", "Espaguetis 500 g", "Coditos 500 g", "Fideos 500 g")
        add("Aceites", "Unidad", "Bottle", "FBC02D", "Aceite de girasol 1 L", "Aceite de soya 1 L", "Aceite 5 L")
        add("Aceites", "Libra", "Jar", "FFF59D", "Manteca de cerdo")
        // ---------------------------------------------------------------- Lácteos y huevos
        add("Lácteos", "Unidad", "Eggs", "F6E7CF", "Huevos (cartón de 30)")
        add("Lácteos", "Unidad", "Carton", "1565C0", "Leche entera 1 L", "Yogur natural 1 L", "Yogur de fresa 1 L")
        add("Lácteos", "Unidad", "Can", "BBDEFB", "Leche condensada lata", "Leche evaporada lata")
        add("Lácteos", "Libra", "Bar", "FFE082", "Queso gouda", "Queso blanco")
        add("Lácteos", "Unidad", "Bar", "FFF176", "Mantequilla 200 g")
        // ---------------------------------------------------------------- Condimentos y salsas
        add("Condimentos", "Unidad", "Bottle", "C62828", "Puré de tomate 400 g", "Kétchup 400 g")
        add("Condimentos", "Unidad", "Jar", "FFF8E1", "Mayonesa 400 g", "Mostaza 200 g")
        add("Condimentos", "Unidad", "Bottle", "A1887F", "Vinagre 1 L", "Vino seco 1 L", "Salsa de soya 150 ml")
        add("Condimentos", "Unidad", "Bag", "FF7043", "Sazón completo", "Comino molido", "Ajo en polvo", "Orégano", "Pimienta molida", "Cubitos de pollo (caja)")
        // ---------------------------------------------------------------- Enlatados
        add("Enlatados", "Unidad", "Can", "90A4AE", "Sardinas en aceite lata", "Atún en lata", "Carne de almuerzo lata", "Salchichas en lata",
            "Frijoles negros en lata", "Maíz dulce en lata", "Pasta de bocadito lata")
        add("Enlatados", "Unidad", "Jar", "FFB74D", "Compota de frutas 113 g", "Mermelada de guayaba 500 g", "Dulce de guayaba en barra")
        // ---------------------------------------------------------------- Panadería y confituras
        add("Panadería", "Unidad", "Bread", "E6A85C", "Pan de molde", "Pan de hamburguesa (paquete)", "Pan de perro (paquete)", "Galletas de soda (paquete)")
        add("Confituras", "Paquete", "Bag", "AB47BC", "Galletas dulces (paquete)", "Galletas rellenas (paquete)", "Caramelos (bolsa)", "Chicles (paquete)")
        add("Confituras", "Unidad", "Bar", "6D4C41", "Chocolate en barra", "Turrón de maní")
        add("Confituras", "Unidad", "Bag", "FFC107", "Papitas fritas (bolsa)", "Maní salado (bolsa)", "Palomitas de maíz (bolsa)")
        // ---------------------------------------------------------------- Congelados
        add("Congelados", "Unidad", "Carton", "F8BBD0", "Helado 1 L", "Helado 4 L")
        add("Congelados", "Paquete", "Bag", "FFE0B2", "Croquetas (paquete)", "Papas prefritas congeladas")
        // ---------------------------------------------------------------- Limpieza
        add("Limpieza", "Unidad", "Bag", "00897B", "Detergente en polvo 1 kg", "Detergente en polvo 500 g")
        add("Limpieza", "Unidad", "Bottle", "26C6DA", "Detergente líquido 1 L", "Lavaplatos líquido 500 ml", "Cloro 1 L", "Desinfectante de pisos 1 L", "Suavizante de ropa 1 L")
        add("Limpieza", "Unidad", "Bar", "4DB6AC", "Jabón de lavar")
        add("Limpieza", "Unidad", "Bag", "B0BEC5", "Esponja de fregar", "Bolsas de basura (paquete)")
        // ---------------------------------------------------------------- Higiene
        add("Higiene", "Unidad", "Bar", "F48FB1", "Jabón de baño")
        add("Higiene", "Unidad", "Bottle", "BA68C8", "Champú 400 ml", "Acondicionador 400 ml", "Desodorante", "Gel de baño 500 ml")
        add("Higiene", "Unidad", "Tube", "EF5350", "Pasta dental 100 ml")
        add("Higiene", "Unidad", "Bag", "90CAF9", "Cepillo dental", "Máquina de afeitar desechable", "Toallas sanitarias (paquete)", "Pañales desechables (paquete)", "Toallitas húmedas (paquete)")
        add("Higiene", "Paquete", "Roll", "ECEFF1", "Papel higiénico (4 rollos)", "Servilletas (paquete)")
        // ---------------------------------------------------------------- Útiles del hogar
        add("Útiles del hogar", "Unidad", "Bag", "78909C", "Fósforos (caja)", "Fosforera", "Velas (paquete)", "Pilas AA (par)", "Bolsas de nylon (paquete)")
    }

    private const val KEY_LOADED = "cuban_market_loaded"

    /** El catálogo se carga una sola vez por negocio (el ajuste viaja a los demás equipos). */
    fun alreadyLoaded(db: ColmadoDatabase): Boolean {
        if (db.settingsQueries.get(KEY_LOADED).executeAsOneOrNull() != null) return true
        // Negocios que lo cargaron antes de existir la marca: si ya están varios productos del catálogo, cuenta como cargado
        val names = items.map { it.name.lowercase() }.toSet()
        return db.catalogQueries.productsFull().executeAsList().count { it.name.trim().lowercase() in names } >= 10
    }

    /** Categorías en el orden del catálogo. */
    val categories: List<String> get() = items.map { it.category }.distinct()

    /**
     * Carga los productos elegidos, sin precio ni costo. Crea las categorías y unidades que falten y
     * se salta los que ya existen con el mismo nombre. Devuelve cuántos se crearon.
     */
    fun load(db: ColmadoDatabase, deviceCode: String, userId: String, chosen: List<MarketItem>): Result<Int> = runCatching {
        val products = ProductService(db, deviceCode)
        val warehouse = WarehouseSettings(db, deviceCode)
        val existing = products.all().map { it.name.trim().lowercase() }.toMutableSet()
        fun categoryId(name: String): String = warehouse.categories().firstOrNull { it.name.equals(name, true) }?.id
            ?: run { warehouse.addCategory(name, userId); warehouse.categories().first { it.name.equals(name, true) }.id }
        fun unitId(name: String): String = warehouse.units().firstOrNull { it.name.equals(name, true) }?.id
            ?: run {
                val def = Nomenclators.units.first { it.name == name }
                warehouse.addUnit(def.name, def.abbreviation, def.decimals, userId)
                warehouse.units().first { it.name.equals(name, true) }.id
            }
        if (alreadyLoaded(db)) error("Los productos del mercado cubano ya se cargaron en este negocio")
        var created = 0
        db.transaction {
            chosen.filter { it.name.trim().lowercase() !in existing }.forEach { item ->
                products.create(
                    ProductInput(
                        name = item.name, categoryId = categoryId(item.category), unitId = unitId(item.unit), barcode = null,
                        costCents = 0, priceCents = 0, minStockMilli = warehouse.defaultMinStockMilli(), favorite = false,
                        art = ProductArtKey.encode(item.shape, item.color),
                    ),
                    userId,
                ).getOrThrow()
                existing += item.name.trim().lowercase()
                created++
            }
            val now = nowMillis()
            db.settingsQueries.put(KEY_LOADED, now.toString(), now)
            db.auditQueries.insert(newId(), now, userId, "MARKET_CATALOG_LOADED", "product", null, created.toString(), deviceCode)
        }
        created
    }

    /** Los del catálogo que todavía no están en Productos. */
    fun missing(db: ColmadoDatabase, deviceCode: String): Set<String> {
        val existing = ProductService(db, deviceCode).all().map { it.name.trim().lowercase() }.toSet()
        return items.filter { it.name.trim().lowercase() !in existing }.map { it.name }.toSet()
    }
}

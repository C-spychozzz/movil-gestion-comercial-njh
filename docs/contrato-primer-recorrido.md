# Contrato del primer recorrido

Contrato de Android y la API para el primer recorrido y las ampliaciones comerciales.

## Preparación y aceptación

1. Aplicar las migraciones a una LocalDB vacía. Precargar estados, menú, permisos, conceptos de kardex y el rol `PROPIETARIO` con sus asignaciones. No precargar usuarios, roles de trabajador ni datos del negocio.
2. Usar un proyecto de Firebase propio. La primera identidad verificada puede vincularse como usuario 1 si la base está vacía; no hay un correo preasignado. En Android: registrar y verificar el correo, crear roles personalizados sin sugerencias seleccionadas, guardar el negocio y abrir el panel desde la confirmación.
3. Probar en línea con la API local: crear categoría y producto, registrar una entrada inicial, confirmar una venta y revisar sus existencias. Ejecutar el recorrido Android por USB y las pruebas de API en una LocalDB aislada. La comprobación sin conexión se hace después del despliegue.

## Contrato HTTP

Prefijo `/api/v1`. Salvo la consulta de arranque, las rutas requieren el token de Firebase por Bearer. El servidor obtiene el UID del token; los tiempos del servidor se devuelven en UTC.

| Ruta | Datos esenciales |
| --- | --- |
| `GET /configuracion/inicial/estado` | `estado`: `REGISTRO_HABILITADO`, `CONFIGURACION_PENDIENTE` o `PROPIETARIO_REGISTRADO`. |
| `POST /configuracion/inicial/propietario` | `nombres` y `apellidos`; para el primer vínculo, correo verificado y base vacía. Responde `201` al vincular y `200` si se repite con el UID vinculado. |
| `POST /usuarios/registro` | `nombres` y `apellidos` más correo verificado. El trabajador nuevo queda `PENDIENTE`, sin rol ni permisos. |
| `POST /configuracion/inicial` | Rol propietario; `nombreComercial`, `roles` personalizados, celular obligatorio, dirección y coordenadas opcionales. `201` guarda roles, negocio y cierre en la misma transacción. `409 CONFIGURACION_YA_COMPLETADA` en solicitudes posteriores. |
| `GET /me` | `uid`, `estado`, `roles` (cero o uno), `permisos`, `opcionesMenu`, `esPropietarioInicial`, `configuracionInicialCompleta`, `validadoEnUtc` y `accesoLocalHastaUtc`. Las opciones incluyen `codigo`, `orden` y `requiereConexion`. Las fechas de acceso local solo se conceden a una cuenta activa tras completar la configuración. |
| `POST /categorias` | `nombre`; `201` devuelve el `idCategoria`. |
| `POST /productos` | `idCategoria`, `sku`, `nombre`, `precioVenta`, `stockMinimo` opcional y los atributos obligatorios si la categoría los define. `201` devuelve el `idProducto`. El stock y la revisión empiezan en cero. |
| `GET /catalogo` | Con permiso de catálogo: `obtenidoEnUtc` y `productos`; cada producto incluye `idProducto`, `sku`, `nombre`, `categoria` (`idCategoria`, `nombre`), `precioVenta` y `activo`. Solo con permiso de stock incluye `stockConfirmado` y `revisionStock`. Valida `If-None-Match` después de autorizar; devuelve `200` o `304`. |
| `GET /negocio` | Con permiso de negocio: `idNegocio`, `nombreComercial`, `direccionFisica`, `celular`, `latitud` y `longitud`. Las coordenadas se proyectan desde `geography` WGS 84; se devuelven juntas o ambas nulas. |
| `POST /movimientos` | `idOperacionMovil`, `idProducto`, `codigoConcepto` y `cantidad`; para ajustes, `motivo` y `revisionStockEsperada`; para compensaciones, `idMovimientoReferencia`. `201` al confirmar, `200` al repetir la misma confirmación. Devuelve `idOperacionMovil`, `idMovimiento`, `idProducto`, `stockConfirmado`, `revisionStock` y `confirmadoEnUtc`. |
| `GET /movimientos/operaciones/{idOperacionMovil}` | Solo el autor con permiso de consultar su kardex. `200` con `idOperacionMovil`, `idMovimiento` y `confirmadoEnUtc`, sin stock. `404` indica que no hay confirmación visible, no un rechazo. |
| `GET /ventas/metodos-pago`, `POST /ventas` | Para registrar: `claveIdempotencia`, `idMetodoPago` y `lineas` con producto y cantidad. El servidor conserva precio y descripción históricos y confirma venta, stock y kardex juntos. Repetir la solicitud devuelve la misma venta. |
| `GET /ventas/{id}`, `POST /ventas/{id}/anulacion` | Consulta autorizada de la venta. La anulación requiere motivo y permiso de compensación; repone el stock una sola vez. Las salidas vinculadas se anulan desde la venta. |
| `POST /reportes/pdf`, `GET /reportes/pdf/{id}/url` | `idSolicitud`, `tipoReporte` (`STOCK` o `MOVIMIENTOS`) y filtros opcionales. El PDF queda en el bucket privado. El autor que conserva el permiso obtiene una URL temporal. |
| `POST /ventas/{id}/boleta-beta`, `GET /ventas/{id}/boleta-beta/{boleta}/{tipo}`, `POST /ventas/{id}/boleta-beta/{boleta}/procesar` | Reserva una boleta de prueba y un correlativo. Autoriza el acceso a `pdf`, `xml` o `cdr` mediante URL temporal y envía el XML firmado al servicio BETA. Si se desconoce el resultado, el siguiente intento consulta el CDR por el mismo documento. |

## Decisiones de implementación

- **Identidad:** comparar el UID con intercalación binaria. La API decide permisos con el rol y estado de SQL Server. `nombre_usuario` es perfil único y opcional. Las filas previas conservan su nombre visible completo sin inferir nombres ni apellidos.
- **Mapa y marca:** Android conserva la pareja de coordenadas, MapLibre y OpenFreeMap. SQL Server almacena un único punto WGS 84. El imagotipo comercial sigue en Android.
- **Ventas anteriores:** `SALIDA_VENTA` sin detalle se conserva para el kardex y clientes antiguos. Se muestra como estimación al precio actual; las ventas nuevas usan su importe histórico y excluyen las anuladas del total del panel.
- **Stock:** serializar escrituras por producto en SQL Server. Persistir stock, revisión, kardex y UUID en una transacción. Si hay conflicto por UUID, releer la confirmación y cotejar autor y contenido; no reevaluar existencias de un movimiento ya confirmado. Solo una compensación total por original, mismo producto y cantidad, sentido inverso. No se permite compensar otra compensación.
- **Envíos:** guardar UUID y contenido antes del `POST`. WorkManager envía los movimientos ordinarios aptos en orden; la entrada inicial, los ajustes y las compensaciones se retoman manualmente en línea. Un intento incierto sin permiso de registro pasa a consulta si se permite. Si la consulta no lo resuelve, se difiere sin bloquear otros envíos ni el catálogo. Una denegación de cuenta detiene el ciclo sin eliminar la cola.
- **Acceso local:** 24 horas desde la validación del servidor, medidas con reloj monotónico; si se reinicia el teléfono o no se puede acreditar el mismo arranque, validar en línea. Aislar SQLite por cuenta, excluir datos operativos y de sesión de respaldos y transferencias, y eliminar de la copia local el stock o los datos del negocio cuando se retiran sus permisos.
- **Errores:** Problem Details con `codigo` estable. `401`: renovar una vez y esperar sesión válida si falla. `403` de cuenta: invalidar acceso local. `403` de registro tras un envío incierto: conservar «Confirmación pendiente». Un rechazo definitivo requiere una operación nueva para corregir el contenido. Red, `429` y `5xx`: aplicar reintentos sin cambiar UUID.

Esta ficha acompaña el primer recorrido. La especificación completa mantiene la matriz de permisos, las transiciones de errores y los modelos de persistencia.

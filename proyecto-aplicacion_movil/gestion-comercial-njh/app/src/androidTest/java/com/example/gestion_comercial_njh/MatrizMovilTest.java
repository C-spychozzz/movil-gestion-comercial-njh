package com.example.gestion_comercial_njh;

import android.os.SystemClock;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.gestion_comercial_njh.data.InventarioRepository;
import com.google.android.material.textfield.TextInputLayout;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.*;

@RunWith(AndroidJUnit4.class)
public class MatrizMovilTest {
    private static final String BASE = BuildConfig.API_URL;
    private static final String CLAVE = "SoloPruebas!31";
    private static final MediaType JSON = MediaType.get("application/json");
    private final OkHttpClient http = new OkHttpClient.Builder()
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build();

    @Test public void recorridoNormalDesdeBaseVacia() throws Exception {
        exigirVarianteAislada();
        reiniciarDatosDeMatriz();
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.PROPIETARIO &&
                    !a.vm.estado().ocupado);
            escribir(R.id.given_names, "Ana", false);
            escribir(R.id.family_names, "Cruz", false);
            escribir(R.id.email, "propietario@example.test", false);
            escribir(R.id.password, CLAVE, false);
            pulsarId(R.id.submit);
            AsistentePropietarioTest.completarAsistente(escenario, false);
            informar("ALTA: formulario del propietario, rol inicial y asistente completado");

            prepararProductoRelease(escenario, "NORMAL-1");
            abrirVentas(escenario);
            seleccionarOpcion(R.id.product, "Cuaderno de prueba (NORMAL-1)");
            escribir(R.id.quantity, "2", false);
            pulsarId(R.id.add);
            escenario.onActivity(MatrizMovilTest::seleccionarPrimerPago);
            pulsarId(R.id.submit);
            esperar(escenario, a -> a.vm.estado().ventaConfirmada != null && !a.vm.estado().ocupado);
            escenario.onActivity(a -> {
                var venta = a.vm.estado().ventaConfirmada;
                assertEquals(1, venta.lineas.size());
                assertEquals(2, venta.lineas.get(0).cantidad);
                assertEquals(0, venta.lineas.get(0).precioUnitarioVenta.compareTo(new java.math.BigDecimal("4.50")));
                assertEquals(0, venta.total.compareTo(new java.math.BigDecimal("9.00")));
                assertFalse(venta.boletaBetaDisponible);
            });
            pulsarId(R.id.sale_actions);
            onView(withText(R.string.sale_show_detail)).check(MatrizMovilTest::pulsarOpcion);
            onView(withText(R.string.sale_lines)).inRoot(isDialog()).check(matches(isDisplayed()));
            pulsarDialogo(android.R.string.ok);

            abrirProductoRelease(escenario, "NORMAL-1");
            escenario.onActivity(a -> assertEquals(Integer.valueOf(3), a.vm.estado().producto().stockConfirmado));
            pulsarId(R.id.history);
            esperar(escenario, a -> a.vm.estado().confirmados != null && a.vm.estado().confirmados.size() == 2);
            escenario.onActivity(a -> {
                var kardex = a.vm.estado().confirmados;
                assertEquals("ENTRADA_INICIAL", kardex.get(1).codigoConcepto);
                assertEquals(5, kardex.get(1).cantidad);
                assertEquals("SALIDA_VENTA", kardex.get(0).codigoConcepto);
                assertEquals(-2, kardex.get(0).cantidad);
                assertNotNull(kardex.get(0).idDetalleVenta);
            });
            informar("VENTA Y KARDEX: 2 × S/ 4.50 = S/ 9.00, saldo 5 → 3");

            volver();
            volver();
            irPorMenu(R.id.reports);
            esperar(escenario, a -> a.vm.estado().reporteStock != null && a.vm.estado().reporteStock.size() == 1);
            seleccionarFiltroProducto(escenario, "Cuaderno de prueba");
            esperar(escenario, a -> a.vm.estado().productoReporte != null && a.vm.estado().filtroAplicado &&
                    a.vm.estado().reporteStock != null && a.vm.estado().reporteStock.size() == 1 &&
                    a.findViewById(R.id.export_pdf).isEnabled());
            escenario.onActivity(a -> assertEquals(3, a.vm.estado().reporteStock.get(0).stockConfirmado));
            desplazarHasta(R.id.export_pdf);
            pulsarId(R.id.export_pdf);
            esperarVisorPdf("NORMAL-1 Cuaderno de prueba 3");

            irPorMenu(R.id.users);
            esperar(escenario, a -> a.vm.estado().trabajadores != null && !a.vm.estado().ocupado);
            escenario.onActivity(a -> assertTrue(a.vm.estado().trabajadores.isEmpty()));
            String trabajador = registrar("trabajador", true);
            assertEquals("PENDIENTE", get(trabajador, "me", 200).getString("estado"));
            esperar(escenario, a -> a.vm.estado().trabajadores != null &&
                    a.vm.estado().trabajadores.stream().anyMatch(t -> t.nombreVisible.equals("Ana Pérez")));
            onView(withId(R.id.retry)).check(matches(withEffectiveVisibility(Visibility.GONE)));
            pulsarFila("Ana Pérez");
            pulsarDialogo(R.string.approve);
            onView(withText("ADMINISTRADOR")).inRoot(isDialog()).check(MatrizMovilTest::pulsarOpcion);
            pulsarDialogo(R.string.save);
            esperar(escenario, a -> a.vm.estado().trabajadores != null &&
                    a.vm.estado().trabajadores.stream().anyMatch(t -> "ACTIVO".equals(t.estado) &&
                            "ADMINISTRADOR".equals(t.rol)));
            escenario.onActivity(a -> a.vm.cerrar());
            entrar(escenario, "trabajador");
            esperar(escenario, a -> a.vm.estado().acceso != null && a.vm.estado().acceso.activo());
            escenario.onActivity(a -> {
                assertEquals(List.of("ADMINISTRADOR"), a.vm.estado().acceso.roles);
                assertTrue(a.vm.estado().permite("USUARIOS.CONSULTAR"));
                assertFalse(a.vm.estado().acceso.esPropietarioInicial);
            });
            informar("USUARIOS: solicitud detectada sin recargar, aprobación e inicio con rol asignado");
        }
    }

    @Test public void distingueCredencialesDeConexionYRecuperaUsuarios() throws Exception {
        exigirVarianteAislada();
        prepararNegocio(rol("CONSULTA", "CATALOGO.CONSULTAR"));
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            esperar(escenario, a -> !a.vm.estado().ocupado);
            escenario.onActivity(a -> a.vm.cerrar());
            esperar(escenario, a -> a.findViewById(R.id.sign_in) != null && a.findViewById(R.id.sign_in).isEnabled());
            escribir(R.id.email, "propietario@example.test", false);
            escribir(R.id.password, "ClaveIncorrecta!42", false);
            pulsarId(R.id.sign_in);
            esperar(escenario, a -> "ERROR_INVALID_CREDENTIAL".equals(a.vm.estado().error));
            onView(withText(R.string.invalid_login)).check(matches(isDisplayed()));
            escenario.onActivity(a -> assertTrue(a.vm.estado().enLinea));

            try {
                avisarAlAnfitrion("desconectar");
                esperarConexion(false);
                escribir(R.id.password, CLAVE, false);
                pulsarId(R.id.sign_in);
                esperar(escenario, 30_000, a -> "SIN_CONEXION".equals(a.vm.estado().error));
                escenario.onActivity(a -> assertFalse(a.vm.estado().enLinea));
            } finally {
                avisarAlAnfitrion("reconectar");
                esperarConexion(true);
            }
            entrar(escenario, "propietario");
            esperar(escenario, a -> a.vm.estado().dashboard != null && !a.vm.estado().ocupado);
            irPorMenu(R.id.users);
            esperar(escenario, a -> a.vm.estado().trabajadores != null && !a.vm.estado().ocupado);
            onView(withId(R.id.retry)).check(matches(withEffectiveVisibility(Visibility.GONE)));
            try {
                avisarAlAnfitrion("desconectar");
                esperarConexion(false);
                esperar(escenario, 30_000, a -> a.findViewById(R.id.retry).isShown() &&
                        a.findViewById(R.id.retry).isEnabled());
                onView(withId(R.id.retry)).check(matches(withText(R.string.retry)));
            } finally {
                avisarAlAnfitrion("reconectar");
                esperarConexion(true);
            }
            esperar(escenario, 30_000, a -> a.vm.estado().enLinea && a.vm.estado().error == null &&
                    a.vm.estado().trabajadores != null && !a.findViewById(R.id.retry).isShown());
            informar("ACCESO Y USUARIOS: rechazo de clave, pérdida de conexión y recuperación diferenciados");
        }
    }

    @Test public void alVolverDelFondoVenceLaSesionTrasQuinceMinutos() throws Exception {
        exigirVarianteAislada();
        prepararNegocio(rol("CONSULTA", "CATALOGO.CONSULTAR"));
        String[] uid = {null};
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            iniciarCaso(escenario, "propietario");
            escenario.onActivity(a -> uid[0] = a.vm.estado().acceso.uid);
        }
        var contexto = InstrumentationRegistry.getInstrumentation().getTargetContext();
        var preferencias = contexto.getSharedPreferences("njh_vigencia_sesion", android.content.Context.MODE_PRIVATE);
        long vence = System.currentTimeMillis() + 2_000;
        assertTrue(preferencias.edit().putLong(uid[0], vence - 15 * 60_000L).commit());
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            esperar(escenario, a -> a.vm.estado().acceso != null && a.vm.estado().acceso.activo());
            escenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            esperar(escenario, 20_000, a -> System.currentTimeMillis() >= vence);
            escenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            esperar(escenario, a -> a.vm.estado().sesionVencida && a.vm.estado().acceso == null);
            onView(withText(R.string.session_idle)).check(matches(isDisplayed()));
            informar("SESIÓN: activa antes del límite y cerrada al regresar tras 15 minutos");
        }
    }

    @Test public void formularioDeProductoUsaControlesPorTipoYLimitaElPrecio() throws Exception {
        exigirVarianteAislada();
        String propietario = prepararNegocio(rol("CONSULTA", "CATALOGO.CONSULTAR"));
        int categoria = post(propietario, "categorias", obj("nombre", "Papelería"), 201).getInt("idCategoria");
        var atributos = List.of(
                List.of("Vencimiento", "FECHA"), List.of("Retornable", "BOOLEANO"),
                List.of("Unidades", "ENTERO"), List.of("Peso", "DECIMAL"));
        for (var atributo : atributos) {
            int id = post(propietario, "atributos", obj("nombre", atributo.get(0),
                    "tipoDato", atributo.get(1)), 201).getInt("idAtributo");
            solicitud(propietario, "PUT", "categorias/" + categoria + "/atributos/" + id,
                    cuerpo(obj("obligatorio", false)), 200);
        }
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            iniciarCaso(escenario, "propietario");
            irPorMenu(R.id.inventory);
            esperar(escenario, a -> !a.vm.estado().cargaCatalogo && a.findViewById(R.id.create_product).isShown());
            pulsarId(R.id.create_product);
            esperar(escenario, a -> !a.vm.estado().ocupado &&
                    a.<android.view.ViewGroup>findViewById(R.id.attributes).getChildCount() == 4);
            escribir(R.id.sku, "CONTROLES-1", false);
            escribir(R.id.name, "Cuaderno de prueba", false);
            for (String importe : List.of("10000.00", "12.345")) {
                escribir(R.id.price, importe, false);
                pulsarId(R.id.submit);
                escenario.onActivity(a -> assertEquals(a.getText(R.string.price_limit),
                        a.<TextInputLayout>findViewById(R.id.price_field).getError()));
            }
            escribir(R.id.price, "9999.99", false);
            escenario.onActivity(a -> {
                var unidades = atributoProducto(a, "Unidades").getEditText();
                var peso = atributoProducto(a, "Peso").getEditText();
                assertEquals(android.text.InputType.TYPE_CLASS_NUMBER, unidades.getInputType() & android.text.InputType.TYPE_MASK_CLASS);
                assertEquals(0, unidades.getInputType() & android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
                assertNotEquals(0, peso.getInputType() & android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
                unidades.setText("8");
                peso.setText("2.50");
                var precio = a.<EditText>findViewById(R.id.price);
                precio.requestFocus();
                androidx.core.view.WindowCompat.getInsetsController(a.getWindow(), precio)
                        .show(androidx.core.view.WindowInsetsCompat.Type.ime());
            });
            esperar(escenario, MatrizMovilTest::tecladoVisible);
            escenario.onActivity(a -> {
                var fecha = atributoProducto(a, "Vencimiento");
                assertNull(fecha.getEditText().getKeyListener());
                assertTrue(fecha.getEditText().performClick());
            });
            onView(isAssignableFrom(android.widget.DatePicker.class)).inRoot(isDialog()).check(matches(isDisplayed()));
            pulsarIdDialogo(android.R.id.button1);
            esperar(escenario, a -> !tecladoVisible(a));
            escenario.onActivity(a ->
                    ((AutoCompleteTextView) atributoProducto(a, "Retornable").getEditText()).showDropDown());
            onView(withText(R.string.attribute_yes)).inRoot(androidx.test.espresso.matcher.RootMatchers.isPlatformPopup())
                    .check(MatrizMovilTest::pulsarOpcion);
            pulsarId(R.id.submit);
            esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.CATALOGO && !tecladoVisible(a));
            abrirUnicoProducto(escenario);
            escenario.onActivity(a -> {
                var producto = a.vm.estado().producto();
                assertEquals(0, producto.precioVenta.compareTo(new java.math.BigDecimal("9999.99")));
                assertEquals(Integer.valueOf(0), producto.stockConfirmado);
            });
            informar("PRODUCTO: controles por tipo, precio máximo, teclado oculto y stock inicial cero");
        }
    }

    private static TextInputLayout atributoProducto(MainActivity actividad, String etiqueta) {
        var atributos = actividad.<android.view.ViewGroup>findViewById(R.id.attributes);
        for (int i = 0; i < atributos.getChildCount(); i++) {
            var campo = (TextInputLayout) atributos.getChildAt(i);
            if (etiqueta.contentEquals(campo.getHint())) return campo;
        }
        throw new AssertionError("No se encontró el atributo " + etiqueta);
    }

    @Test public void altaYVentaConValidacionesDesdeLaInterfaz() throws Exception {
        exigirVarianteAislada();
        prepararNegocio(rol("CONSULTA", "CATALOGO.CONSULTAR"));
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            esperar(escenario, a -> !a.vm.estado().ocupado);
            escenario.onActivity(a -> a.vm.cerrar());
            esperar(escenario, a -> a.findViewById(R.id.sign_in) != null && a.findViewById(R.id.sign_in).isShown()
                    && a.findViewById(R.id.sign_in).isEnabled());
            escenario.onActivity(a -> {
                var correo = a.<TextInputLayout>findViewById(R.id.email_field);
                var clave = a.<TextInputLayout>findViewById(R.id.password_field);
                assertNull(correo.getError());
                assertNull(clave.getError());
                correo.getEditText().setText("correo-invalido");
                assertTrue(a.findViewById(R.id.sign_in).performClick());
                assertEquals(a.getText(R.string.owner_invalid_email), correo.getError());
                assertEquals(a.getText(R.string.owner_required_password), clave.getError());
                assertTrue(correo.getEditText().hasFocus());
                assertTrue(clave.isEndIconVisible());
                correo.getEditText().setText("  propietario@example.test  ");
                clave.getEditText().setText(CLAVE);
                assertTrue(a.findViewById(R.id.sign_in).performClick());
            });
            esperar(escenario, a -> a.vm.estado().dashboard != null);
            informar("ACCESO: errores inline tras enviar, foco en correo, ojo disponible e inicio con correo normalizado");
            onView(withId(R.id.sales_value)).check(matches(withText(R.string.dashboard_no_sales)));
            irPorMenu(R.id.sales);
            esperar(escenario, a -> !a.vm.estado().ocupado && !a.vm.estado().cargaCatalogo);
            onView(withText(R.string.sale_no_products)).check(matches(isDisplayed()));
            onView(withId(R.id.add)).check(matches(org.hamcrest.Matchers.not(isEnabled())));
            prepararProductoRelease(escenario, "REL-UI");
            abrirVentas(escenario);
            pulsarId(R.id.submit);
            onView(withText(R.string.sale_need_lines)).check(matches(isDisplayed()));
            seleccionarOpcion(R.id.product, "Cuaderno de prueba (REL-UI)");
            escribir(R.id.quantity, "0", false);
            pulsarId(R.id.add);
            escenario.onActivity(a -> assertNotNull(a.<TextInputLayout>findViewById(R.id.quantity_field).getError()));
            escribir(R.id.quantity, "6", false);
            pulsarId(R.id.add);
            escenario.onActivity(a -> assertNotNull("La cantidad mayor al stock debe indicarse antes del envío",
                    a.<TextInputLayout>findViewById(R.id.quantity_field).getError()));
            escribir(R.id.quantity, "2", false);
            pulsarId(R.id.add);
            pulsarId(R.id.submit);
            escenario.onActivity(a -> assertTrue(a.findViewById(R.id.payment_error).isShown()));
            escenario.onActivity(MatrizMovilTest::seleccionarPrimerPago);
            pulsarId(R.id.submit);
            esperar(escenario, a -> !a.vm.estado().ocupado && !a.vm.estado().cargaCatalogo &&
                    a.vm.estado().ventaConfirmada != null);
            onView(withId(R.id.receipt)).check(matches(isDisplayed()));
            escenario.onActivity(a -> assertEquals(0, a.vm.estado().ventaConfirmada.total.compareTo(new java.math.BigDecimal("9.00"))));
            pulsarId(R.id.submit);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().ventaConfirmada == null);
            escenario.onActivity(a -> assertEquals(0, a.<android.view.ViewGroup>findViewById(R.id.lines).getChildCount()));
            informar("VENTA: sin stock, sin líneas, cantidad cero y superior al saldo, pago requerido, confirmación y nueva venta");
            irPorMenu(R.id.dashboard);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().dashboard != null);
            for (int id : new int[]{R.id.stock_chart, R.id.activity_chart, R.id.sales_chart}) {
                onView(withId(id)).perform(scrollTo()).check(matches(isDisplayed()));
            }
            pulsarId(R.id.sales_details);
            onView(withId(R.id.sales_values)).perform(scrollTo()).check(matches(isDisplayed()));
            escenario.onActivity(a -> {
                var linea = a.<com.github.mikephil.charting.charts.LineChart>findViewById(R.id.sales_chart);
                assertEquals(7, linea.getData().getEntryCount());
                assertEquals(9f, linea.getData().getYMax(), 0.01f);
            });
            informar("DASHBOARD: tres gráficas visibles, siete días y venta confirmada por S/ 9.00");
        }
    }

    @Test public void paginaKardexReportesYAuditoriaDesdeSusControles() throws Exception {
        exigirVarianteAislada();
        String propietario = prepararNegocio(rol("ALMACEN", "CATALOGO.CONSULTAR",
                "INVENTARIO.CONSULTAR_STOCK", "KARDEX.CONSULTAR_PROPIO",
                "INVENTARIO.REGISTRAR_ABASTECIMIENTO"));
        String almacen = registrar("almacen", true);
        post(propietario, "usuarios/2/estado", obj("accion", "APROBAR", "rol", "ALMACEN"), 200);
        int categoria = post(propietario, "categorias", obj("nombre", "Papelería"), 201).getInt("idCategoria");
        long producto = post(propietario, "productos", obj("idCategoria", categoria, "sku", "HIST-1",
                "nombre", "Cuaderno de historial", "precioVenta", 4.50), 201).getLong("idProducto");
        var ids = new java.util.ArrayList<Long>();
        for (int i = 0; i < 32; i++) {
            String concepto = i == 0 ? "ENTRADA_INICIAL" : "ENTRADA_ABASTECIMIENTO";
            ids.add(post(i == 31 ? almacen : propietario, "movimientos", obj("idOperacionMovil", UUID.randomUUID().toString(),
                    "idProducto", producto, "codigoConcepto", concepto, "cantidad", 1), 201).getLong("idMovimiento"));
        }
        for (int i = 1; i <= 31; i++) {
            post(propietario, "productos", obj("idCategoria", categoria, "sku", "CERO-" + i,
                    "nombre", "Sin movimientos " + i, "precioVenta", 3), 201);
        }
        java.util.Collections.reverse(ids);

        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            iniciarCaso(escenario, "propietario");
            irPorMenu(R.id.inventory);
            escribir(R.id.search, "HIST-1", false);
            abrirUnicoProducto(escenario);
            pulsarId(R.id.history);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().confirmados != null &&
                    a.vm.estado().confirmados.size() == 30);
            abrirFilaReciclada(escenario, 3);
            var contexto = InstrumentationRegistry.getInstrumentation().getTargetContext();
            onView(withText(org.hamcrest.Matchers.containsString(contexto.getString(R.string.movement_id, ids.get(0)))))
                    .inRoot(isDialog()).check(matches(isDisplayed()));
            onView(withText(R.string.compensate)).inRoot(isDialog()).check(matches(isDisplayed()));
            pulsarDialogo(R.string.compensate);
            onView(withId(R.id.reference)).check(matches(isDisplayed()));
            onView(withId(R.id.quantity)).check(matches(org.hamcrest.Matchers.not(isEnabled())));
            int[] margenTexto = new int[1];
            escenario.onActivity(a -> {
                var concepto = a.<EditText>findViewById(R.id.concept);
                margenTexto[0] = a.<EditText>findViewById(R.id.quantity).getPaddingStart();
                assertEquals(margenTexto[0], concepto.getPaddingStart());
            });
            volver();
            pulsarIdDialogo(android.R.id.button1);
            pulsarId(R.id.history);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().confirmados != null &&
                    a.vm.estado().confirmados.size() == 30);
            pulsarId(R.id.more);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().confirmados.size() == ids.size());
            escenario.onActivity(a -> assertEquals(ids, a.vm.estado().confirmados.stream()
                    .map(m -> m.idMovimiento).collect(java.util.stream.Collectors.toList())));
            onView(withId(R.id.more)).check(matches(withEffectiveVisibility(Visibility.GONE)));
            informar("KARDEX general: 30 + 2 movimientos, orden exacto, sin duplicados, detalle y opción de compensar");

            volver();
            volver();
            escribir(R.id.search, "CERO-31", false);
            abrirUnicoProducto(escenario);
            pulsarId(R.id.history);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().confirmados != null &&
                    a.<RecyclerView>findViewById(R.id.rows).findViewHolderForAdapterPosition(3) != null);
            onView(org.hamcrest.Matchers.allOf(withId(R.id.summary), withText(R.string.no_confirmed)))
                    .check(matches(isDisplayed()));
            volver();
            volver();
            irPorMenu(R.id.reports);
            escenario.onActivity(a -> {
                var productoFiltro = a.<EditText>findViewById(R.id.product);
                assertEquals(margenTexto[0], productoFiltro.getPaddingStart());
                assertEquals(android.view.View.TEXT_ALIGNMENT_VIEW_START, productoFiltro.getTextAlignment());
                assertEquals(a.findViewById(R.id.mode).getLeft(), a.findViewById(R.id.product_box).getLeft());
            });
            informar("ALINEACIÓN: el filtro Producto comparte el margen exterior del formulario y el margen interior de los campos");
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().reporteStock != null &&
                    a.vm.estado().reporteStock.size() == 30);
            desplazarHasta(R.id.more);
            pulsarId(R.id.more);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().reporteStock.size() == 32);
            var stockEsperado = new java.util.ArrayList<>(List.of("HIST-1"));
            for (int i = 1; i <= 31; i++) stockEsperado.add("CERO-" + i);
            escenario.onActivity(a -> assertEquals(stockEsperado, a.vm.estado().reporteStock.stream()
                    .map(fila -> fila.sku).collect(java.util.stream.Collectors.toList())));
            seleccionarFiltroProducto(escenario, "Sin movimientos 31");
            esperar(escenario, a -> a.vm.estado().reporteStock != null && a.vm.estado().reporteStock.size() == 1 &&
                    "CERO-31".equals(a.vm.estado().reporteStock.get(0).sku));
            escenario.onActivity(a -> assertEquals(0, a.vm.estado().reporteStock.get(0).stockConfirmado));
            onView(withId(R.id.export_pdf)).check(matches(isEnabled()));
            seleccionarFiltroProducto(escenario, "Cuaderno de historial");
            esperar(escenario, a -> a.vm.estado().reporteStock != null && a.vm.estado().reporteStock.size() == 1);
            onView(withText("Cuaderno de historial")).check(matches(isDisplayed()));
            desplazarHasta(R.id.report_movements);
            onView(withId(R.id.report_movements)).check((control, error) -> {
                if (error != null) throw error;
                assertTrue(control.isEnabled());
                control.performClick();
                assertTrue(((android.widget.RadioButton) control).isChecked());
            });
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().reporteMovimientos != null &&
                    a.vm.estado().reporteMovimientos.size() == 30);
            desplazarHasta(R.id.more);
            pulsarId(R.id.more);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().reporteMovimientos.size() == ids.size());
            escenario.onActivity(a -> assertEquals(ids, a.vm.estado().reporteMovimientos.stream()
                    .map(m -> m.idMovimiento).collect(java.util.stream.Collectors.toList())));
            var hoy = java.time.LocalDate.now();
            fijarFecha(R.id.from, hoy.plusDays(2));
            fijarFecha(R.id.to, hoy.plusDays(1));
            onView(withText(R.string.date_range_error)).check(matches(isDisplayed()));
            fijarFecha(R.id.to, hoy.plusDays(3));
            esperar(escenario, a -> a.vm.estado().reporteMovimientos != null && a.vm.estado().reporteMovimientos.isEmpty());
            onView(withText(R.string.empty_results)).check(matches(isDisplayed()));
            onView(withId(R.id.export_pdf)).check(matches(org.hamcrest.Matchers.not(isEnabled())));
            pulsarId(R.id.clear);
            esperar(escenario, a -> a.vm.estado().reporteMovimientos != null && a.vm.estado().reporteMovimientos.size() == 30);
            informar("REPORTES: stock y movimientos, producto específico, fechas invertidas, rango vacío, limpiar y paginar");

            irPorMenu(R.id.inventory);
            escenario.onActivity(a -> {
                var buscador = a.<EditText>findViewById(R.id.search);
                assertTrue(buscador.requestFocus());
                androidx.core.view.WindowCompat.getInsetsController(a.getWindow(), buscador)
                        .show(androidx.core.view.WindowInsetsCompat.Type.ime());
            });
            esperar(escenario, MatrizMovilTest::tecladoVisible);
            escribir(R.id.search, "HIST", false);
            escenario.onActivity(a -> {
                assertTrue(a.findViewById(R.id.search).hasFocus());
                assertTrue("El teclado debe seguir visible mientras se edita la búsqueda", tecladoVisible(a));
            });
            irPorMenu(R.id.audit);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().eventos != null &&
                    a.vm.estado().eventos.size() == 30 && !tecladoVisible(a));
            onView(org.hamcrest.Matchers.allOf(withText(R.string.audit), isDescendantOfA(withId(R.id.toolbar))))
                    .check(matches(isDisplayed()));
            onView(org.hamcrest.Matchers.allOf(withText(R.string.audit), isDescendantOfA(withId(R.id.body))))
                    .check(doesNotExist());
            informar("NAVEGACIÓN: el teclado se mantiene al editar y se cierra al pasar a Auditoría, con un solo título");
            abrirFilaReciclada(escenario, 0);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().evento != null);
            assertFalse(textoVisible(R.id.author).isBlank());
            volver();
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().eventos.size() == 30);
            pulsarId(R.id.more);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().eventos.size() > 30);
            escenario.onActivity(a -> {
                long previo = Long.MAX_VALUE;
                for (var evento : a.vm.estado().eventos) {
                    assertTrue(evento.idEvento < previo);
                    previo = evento.idEvento;
                }
            });
            informar("AUDITORÍA: detalle con autor y segunda página de eventos en orden, sin duplicados");

            iniciarCaso(escenario, "almacen");
            escribir(R.id.search, "HIST-1", false);
            abrirUnicoProducto(escenario);
            onView(withText(R.string.my_movements)).check(matches(isDisplayed()));
            pulsarId(R.id.history);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().confirmados != null);
            escenario.onActivity(a -> assertEquals(List.of(ids.get(0)), a.vm.estado().confirmados.stream()
                    .map(m -> m.idMovimiento).collect(java.util.stream.Collectors.toList())));
            abrirFilaReciclada(escenario, 3);
            onView(withText(R.string.compensate)).inRoot(isDialog()).check(doesNotExist());
            pulsarDialogo(android.R.string.ok);
            volver();
            volver();
            onView(withContentDescription(R.string.open_menu)).check(MatrizMovilTest::pulsar);
            onView(org.hamcrest.Matchers.allOf(withId(R.id.audit), isDescendantOfA(withId(R.id.navigation))))
                    .check(doesNotExist());
            onView(org.hamcrest.Matchers.allOf(withId(R.id.reports), isDescendantOfA(withId(R.id.navigation))))
                    .check(doesNotExist());
            informar("ALMACÉN: historial propio de un movimiento, sin compensar ni acceder a Reportes o Auditoría");
        }
    }

    private static void abrirFilaReciclada(ActivityScenario<MainActivity> escenario, int posicion) {
        esperar(escenario, a -> {
            RecyclerView lista = a.findViewById(R.id.rows);
            return lista != null && lista.findViewHolderForAdapterPosition(posicion) != null;
        });
        escenario.onActivity(a -> assertTrue(a.<RecyclerView>findViewById(R.id.rows)
                .findViewHolderForAdapterPosition(posicion).itemView.performClick()));
    }

    private static void seleccionarFiltroProducto(ActivityScenario<MainActivity> escenario, String nombre) {
        esperar(escenario, a -> a.findViewById(R.id.product).isShown());
        desplazarHasta(R.id.product);
        onView(withId(R.id.product)).check((control, error) -> {
            if (error != null) throw error;
            var auto = (AutoCompleteTextView) control;
            var adaptador = auto.getAdapter();
            assertNotNull("El filtro de producto no tiene opciones", adaptador);
            for (int i = 0; i < adaptador.getCount(); i++) {
                var opcion = String.valueOf(adaptador.getItem(i));
                if (opcion.contains(nombre)) {
                    auto.setText(opcion, false);
                    var seleccion = auto.getOnItemClickListener();
                    assertNotNull("El filtro de producto no admite selección", seleccion);
                    seleccion.onItemClick(null, auto, i, adaptador.getItemId(i));
                    return;
                }
            }
            fail("No se encontró el producto en el filtro: " + nombre);
        });
    }

    private static void fijarFecha(int campo, java.time.LocalDate fecha) {
        desplazarHasta(campo);
        pulsarId(campo);
        onView(isAssignableFrom(android.widget.DatePicker.class)).inRoot(isDialog()).check((control, error) -> {
            if (error != null) throw error;
            ((android.widget.DatePicker) control).updateDate(fecha.getYear(), fecha.getMonthValue() - 1, fecha.getDayOfMonth());
        });
        pulsarIdDialogo(android.R.id.button1);
    }

    private static void desplazarHasta(int id) {
        onView(withId(id)).perform(androidx.test.espresso.action.ViewActions.scrollTo());
    }

    @Test public void cargaPrevisualizaYRetiraLaFotoDelProducto() throws Exception {
        exigirVarianteAislada();
        String propietario = prepararNegocio(rol("CONSULTA", "CATALOGO.CONSULTAR", "IMAGEN.CONSULTAR"));
        registrar("consulta", true);
        post(propietario, "usuarios/2/estado", obj("accion", "APROBAR", "rol", "CONSULTA"), 200);
        int categoria = post(propietario, "categorias", obj("nombre", "Papelería"), 201).getInt("idCategoria");
        post(propietario, "productos", obj("idCategoria", categoria, "sku", "FOTO-1",
                "nombre", "Producto con foto", "precioVenta", 4.50), 201);
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            iniciarCaso(escenario, "propietario");
            irPorMenu(R.id.inventory);
            abrirUnicoProducto(escenario);
            pulsarId(R.id.images);
            esperar(escenario, a -> !a.vm.estado().ocupado);
            pulsarId(R.id.pick);
            esperarNodoExterno(nodo -> !BuildConfig.APPLICATION_ID.contentEquals(nodo.getPackageName()));
            retrocesoDelSistema();
            onView(withText(R.string.no_images)).check(matches(isDisplayed()));
            seleccionarArchivo(R.id.pick, "njh-invalida-prueba.png");
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().error != null);
            onView(withText(R.string.image_invalid)).check(matches(isDisplayed()));
            seleccionarArchivo(R.id.pick, "njh-transparente-prueba.png");
            esperar(escenario, a -> a.findViewById(R.id.upload).isShown() && !a.vm.estado().ocupado);
            onView(withId(R.id.upload_preview)).check(matches(isDisplayed()));
            assertNotNull(bitmapEn(R.id.upload_preview));
            pulsarId(R.id.upload);
            esperar(escenario, a -> a.vm.estado().imagenes != null && a.vm.estado().imagenes.size() == 1 &&
                    !a.vm.estado().ocupado && !a.vm.estado().cargaCatalogo);
            volver();
            esperar(escenario, a -> tieneBitmap(a.findViewById(R.id.photo)));
            volver();
            esperar(escenario, a -> {
                RecyclerView lista = a.findViewById(R.id.products);
                var fila = lista.findViewHolderForAdapterPosition(0);
                return fila != null && tieneBitmap(fila.itemView.findViewById(R.id.photo));
            });
            abrirUnicoProducto(escenario);
            pulsarId(R.id.images);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().imagenes != null);
            var contexto = InstrumentationRegistry.getInstrumentation().getTargetContext();
            pulsarFila(contexto.getString(R.string.image_item, 1));
            esperar(escenario, a -> tieneBitmap(a.findViewById(R.id.preview)) && !a.vm.estado().ocupado);
            onView(withId(R.id.preview)).check(matches(isDisplayed()));
            informar("FOTOS: cancelación, archivo inválido, previsualización, miniatura y vista persistente");

            iniciarCaso(escenario, "consulta");
            abrirUnicoProducto(escenario);
            pulsarId(R.id.images);
            esperar(escenario, a -> !a.vm.estado().ocupado);
            pulsarFila(contexto.getString(R.string.image_item, 1));
            esperar(escenario, a -> tieneBitmap(a.findViewById(R.id.preview)));
            onView(withId(R.id.pick)).check(matches(withEffectiveVisibility(Visibility.GONE)));
            onView(withId(R.id.remove)).check(matches(withEffectiveVisibility(Visibility.GONE)));

            iniciarCaso(escenario, "propietario");
            irPorMenu(R.id.inventory);
            abrirUnicoProducto(escenario);
            pulsarId(R.id.images);
            esperar(escenario, a -> !a.vm.estado().ocupado);
            pulsarFila(contexto.getString(R.string.image_item, 1));
            esperar(escenario, a -> !a.vm.estado().ocupado && a.findViewById(R.id.remove).isShown());
            pulsarId(R.id.remove);
            pulsarDialogo(R.string.remove_image);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().imagenes != null &&
                    a.vm.estado().imagenes.isEmpty());
            onView(withText(R.string.no_images)).check(matches(isDisplayed()));
            informar("FOTOS: CONSULTA visualizó sin gestionar; propietario retiró la foto");
        }
    }

    @Test public void guardaReemplazaYQuitaElImagotipoDelNegocio() throws Exception {
        exigirVarianteAislada();
        prepararNegocio(rol("CONSULTA", "CATALOGO.CONSULTAR"));
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            iniciarCaso(escenario, "propietario");
            irPorMenu(R.id.settings);
            abrirPerfil(escenario);
            if (bitmapEn(R.id.mark_preview) != null) pulsarId(R.id.remove_mark);
            seleccionarArchivo(R.id.choose_mark, "njh-transparente-prueba.png");
            var transparente = bitmapEn(R.id.mark_preview);
            assertNotNull(transparente);
            assertTrue(transparente.hasAlpha());
            pulsarId(R.id.mark_preview);
            onView(withContentDescription(R.string.business_image)).inRoot(isDialog()).check(matches(isDisplayed()))
                    .check((control, error) -> {
                        if (error != null) throw error;
                        var fondo = (android.graphics.drawable.ColorDrawable) ((android.view.View) control.getParent()).getBackground();
                        assertEquals(android.graphics.Color.BLACK, fondo.getColor());
                        var imagen = (android.widget.ImageView) control;
                        float[] matriz = new float[9];
                        imagen.getImageMatrix().getValues(matriz);
                        float inicial = matriz[android.graphics.Matrix.MSCALE_X];
                        long tiempo = SystemClock.uptimeMillis();
                        tocar(control, 0.5f, tiempo);
                        tocar(control, 0.5f, tiempo + 100);
                        imagen.getImageMatrix().getValues(matriz);
                        assertTrue("El doble toque debe ampliar el imagotipo", matriz[android.graphics.Matrix.MSCALE_X] > inicial);
                    });
            retrocesoDelSistema();
            esperarNodoExterno(nodo -> (BuildConfig.APPLICATION_ID + ":id/choose_mark").equals(nodo.getViewIdResourceName()));
            guardarPerfil(escenario);
        }
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.DASHBOARD && !a.vm.estado().ocupado);
            onView(withContentDescription(R.string.open_menu)).check(MatrizMovilTest::pulsar);
            esperar(escenario, a -> a.<androidx.drawerlayout.widget.DrawerLayout>findViewById(R.id.drawer)
                    .isDrawerOpen(androidx.core.view.GravityCompat.START));
            onView(org.hamcrest.Matchers.allOf(withId(R.id.mark), isDescendantOfA(withId(R.id.navigation))))
                    .check((control, error) -> {
                        if (error != null) throw error;
                        assertTrue("El menú abierto debe mostrar el imagotipo guardado", tieneBitmap(control));
                        var bitmap = ((android.graphics.drawable.BitmapDrawable) ((android.widget.ImageView) control)
                                .getDrawable()).getBitmap();
                        assertNotEquals(android.graphics.Bitmap.Config.HARDWARE, bitmap.getConfig());
                    });
            onView(org.hamcrest.Matchers.allOf(withId(R.id.settings), isDescendantOfA(withId(R.id.navigation))))
                    .check(MatrizMovilTest::pulsar);
            abrirPerfil(escenario);
            assertTrue(bitmapEn(R.id.mark_preview).hasAlpha());
            seleccionarArchivo(R.id.choose_mark, "njh-reemplazo-prueba.jpg");
            assertFalse(bitmapEn(R.id.mark_preview).hasAlpha());
            guardarPerfil(escenario);
            abrirPerfil(escenario);
            assertFalse(bitmapEn(R.id.mark_preview).hasAlpha());
            pulsarId(R.id.remove_mark);
            guardarPerfil(escenario);
            abrirPerfil(escenario);
            assertNull(bitmapEn(R.id.mark_preview));
            informar("IMAGOTIPO: vista previa, doble toque en visor oscuro, reapertura con PNG transparente, menú, reemplazo y eliminación");
        }
    }

    private static boolean tieneBitmap(android.view.View vista) {
        return vista instanceof android.widget.ImageView && vista.isShown() &&
                ((android.widget.ImageView) vista).getDrawable() instanceof android.graphics.drawable.BitmapDrawable;
    }

    private static android.graphics.Bitmap bitmapEn(int id) {
        android.graphics.Bitmap[] foto = {null};
        onView(withId(id)).check((control, error) -> {
            if (error != null) throw error;
            if (tieneBitmap(control)) foto[0] = ((android.graphics.drawable.BitmapDrawable)
                    ((android.widget.ImageView) control).getDrawable()).getBitmap();
        });
        return foto[0];
    }

    private static void seleccionarArchivo(int selector, String nombre) {
        pulsarId(selector);
        var raiz = esperarNodoExterno(nodo -> !BuildConfig.APPLICATION_ID.contentEquals(nodo.getPackageName()));
        Predicate<android.view.accessibility.AccessibilityNodeInfo> esArchivo = nodo ->
                nombre.contentEquals(String.valueOf(nodo.getText())) ||
                        String.valueOf(nodo.getContentDescription()).startsWith(nombre + ",");
        var archivo = buscarNodo(raiz, esArchivo);
        if (archivo == null) {
            var menu = esperarNodoExterno(nodo -> {
                String descripcion = String.valueOf(nodo.getContentDescription());
                return descripcion.equals("Show roots") || descripcion.equals("Mostrar raíces") ||
                        descripcion.equals("Mostrar orígenes") || descripcion.equals("Mostrar ubicaciones");
            });
            pulsarNodo(menu);
            pulsarNodo(esperarNodoExterno(nodo -> List.of("Downloads", "Descargas").contains(String.valueOf(nodo.getText()))));
            archivo = esperarNodoExterno(esArchivo);
        }
        pulsarNodo(archivo);
        esperarNodoExterno(nodo -> BuildConfig.APPLICATION_ID.contentEquals(nodo.getPackageName()));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static android.view.accessibility.AccessibilityNodeInfo esperarNodoExterno(
            Predicate<android.view.accessibility.AccessibilityNodeInfo> condicion) {
        var ui = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        long limite = SystemClock.elapsedRealtime() + 10_000;
        do {
            var raiz = ui.getRootInActiveWindow();
            var nodo = buscarNodo(raiz, condicion);
            if (nodo != null) return nodo;
            SystemClock.sleep(120);
        } while (SystemClock.elapsedRealtime() < limite);
        throw new AssertionError("No se encontró el control esperado en el selector de Android");
    }

    private static android.view.accessibility.AccessibilityNodeInfo buscarNodo(
            android.view.accessibility.AccessibilityNodeInfo nodo,
            Predicate<android.view.accessibility.AccessibilityNodeInfo> condicion) {
        if (nodo == null || nodo.getPackageName() == null) return null;
        if (condicion.test(nodo)) return nodo;
        for (int i = 0; i < nodo.getChildCount(); i++) {
            var encontrado = buscarNodo(nodo.getChild(i), condicion);
            if (encontrado != null) return encontrado;
        }
        return null;
    }

    private static void pulsarNodo(android.view.accessibility.AccessibilityNodeInfo nodo) {
        for (var padre = nodo; padre != null; padre = padre.getParent()) {
            if (padre.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
                return;
        }
        var limites = new android.graphics.Rect();
        nodo.getBoundsInScreen(limites);
        assertFalse("El archivo de prueba está fuera de pantalla", limites.isEmpty());
        var ui = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        long tiempo = SystemClock.uptimeMillis();
        for (int accion : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
            var evento = android.view.MotionEvent.obtain(tiempo, SystemClock.uptimeMillis(), accion,
                    limites.exactCenterX(), limites.exactCenterY(), 0);
            evento.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            try {
                assertTrue("Android rechazó el toque en el selector de archivos", ui.injectInputEvent(evento, true));
            } finally {
                evento.recycle();
            }
        }
    }

    private static void retrocesoDelSistema() {
        var ui = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        assertTrue(ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    @Test public void guardaCambiaYCancelaLaUbicacionDesdeElMapa() throws Exception {
        exigirVarianteAislada();
        String propietario = prepararNegocio(rol("CONSULTA", "CATALOGO.CONSULTAR", "NEGOCIO.CONSULTAR"));
        registrar("consulta", true);
        post(propietario, "usuarios/2/estado", obj("accion", "APROBAR", "rol", "CONSULTA"), 200);
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            iniciarCaso(escenario, "propietario");
            irPorMenu(R.id.settings);
            abrirPerfil(escenario);
            marcarEnMapa(0.5f);
            pulsarIdDialogo(R.id.save);
            var primero = coordenadasVisibles();
            assertEquals(2, primero.size());
            guardarPerfil(escenario);
            abrirPerfil(escenario);
            assertEquals(primero, coordenadasVisibles());

            marcarEnMapa(0.7f);
            pulsarIdDialogo(R.id.cancel);
            assertEquals(primero, coordenadasVisibles());
            marcarEnMapa(0.7f);
            pulsarIdDialogo(R.id.save);
            var segundo = coordenadasVisibles();
            assertEquals(2, segundo.size());
            assertNotEquals(primero, segundo);
            guardarPerfil(escenario);
            abrirPerfil(escenario);
            assertEquals(segundo, coordenadasVisibles());
            informar("UBICACIÓN: dos puntos elegidos tocando el mapa, persistencia al reabrir y cancelación sin cambios");

            pulsarId(R.id.map);
            pulsarIdDialogo(R.id.manual_coordinates);
            escribir(R.id.latitude, "91", true);
            pulsarDialogo(R.string.save);
            onView(withText(R.string.coordinates_invalid)).inRoot(isDialog()).check(matches(isDisplayed()));
            pulsarDialogo(R.string.clear_coordinates);
            assertEquals("", textoVisible(R.id.location));
            guardarPerfil(escenario);
            abrirPerfil(escenario);
            assertEquals("", textoVisible(R.id.location));
            informar("UBICACIÓN: rechazó latitud inválida y persistió la eliminación");

            iniciarCaso(escenario, "consulta");
            irPorMenu(R.id.settings);
            onView(withId(R.id.edit)).check(matches(withEffectiveVisibility(Visibility.GONE)));
            informar("UBICACIÓN: el rol CONSULTA puede abrir Configuración y no puede editar el perfil");
        }
    }

    private static void marcarEnMapa(float horizontal) {
        pulsarId(R.id.map);
        long limite = SystemClock.elapsedRealtime() + 25_000;
        boolean[] listo = {false};
        do {
            onView(withId(R.id.current_location)).inRoot(isDialog()).check((control, error) -> {
                if (error != null) throw error;
                listo[0] = control.isEnabled();
            });
            if (!listo[0]) SystemClock.sleep(200);
        } while (!listo[0] && SystemClock.elapsedRealtime() < limite);
        assertTrue("El mapa no terminó de cargar el estilo OpenFreeMap", listo[0]);
        onView(withId(R.id.map_container)).inRoot(isDialog()).check((vista, error) -> {
            if (error != null) throw error;
            tocar(vista, horizontal, SystemClock.uptimeMillis());
        });
        long gesto = SystemClock.elapsedRealtime() + 3_000;
        listo[0] = false;
        do {
            onView(withId(R.id.save)).inRoot(isDialog()).check((control, error) -> {
                if (error != null) throw error;
                listo[0] = control.isEnabled();
            });
            if (!listo[0]) SystemClock.sleep(100);
        } while (!listo[0] && SystemClock.elapsedRealtime() < gesto);
        assertTrue("Tocar el mapa debe habilitar Guardar", listo[0]);
    }

    private static void tocar(android.view.View vista, float horizontal, long tiempo) {
        for (int accion : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
            long instante = tiempo + (accion == android.view.MotionEvent.ACTION_UP ? 30 : 0);
            var toque = android.view.MotionEvent.obtain(tiempo, instante, accion,
                    vista.getWidth() * horizontal, vista.getHeight() * 0.5f, 0);
            toque.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            vista.dispatchTouchEvent(toque);
            toque.recycle();
        }
    }

    private static void abrirPerfil(ActivityScenario<MainActivity> escenario) {
        esperar(escenario, a -> a.findViewById(R.id.edit) != null && a.findViewById(R.id.edit).isShown());
        pulsarId(R.id.edit);
        onView(withId(R.id.choose_mark)).check(matches(isEnabled()));
    }

    private static void guardarPerfil(ActivityScenario<MainActivity> escenario) {
        pulsarId(R.id.submit);
        esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.PREFERENCIAS &&
                !a.vm.estado().ocupado);
    }

    private static String textoVisible(int id) {
        String[] texto = {null};
        onView(withId(id)).check((control, error) -> {
            if (error != null) throw error;
            texto[0] = ((android.widget.TextView) control).getText().toString();
        });
        return texto[0];
    }

    private static List<java.math.BigDecimal> coordenadasVisibles() {
        var numeros = java.util.regex.Pattern.compile("-?\\d+(?:\\.\\d+)?").matcher(textoVisible(R.id.location));
        var coordenadas = new java.util.ArrayList<java.math.BigDecimal>();
        while (numeros.find()) coordenadas.add(new java.math.BigDecimal(numeros.group()).stripTrailingZeros());
        return coordenadas;
    }

    @Test public void editaDesactivaYReactivaElCatalogoDesdeInventario() throws Exception {
        exigirVarianteAislada();
        String propietario = prepararNegocio(rol("CONSULTA", "CATALOGO.CONSULTAR"));
        registrar("consulta", true);
        post(propietario, "usuarios/2/estado", obj("accion", "APROBAR", "rol", "CONSULTA"), 200);
        int categoria = post(propietario, "categorias", obj("nombre", "Papelería de prueba"), 201)
                .getInt("idCategoria");
        post(propietario, "productos", obj("idCategoria", categoria, "sku", "UI-1",
                "nombre", "Cuaderno de prueba", "precioVenta", 4.50), 201);

        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            iniciarCaso(escenario, "propietario");
            irPorMenu(R.id.inventory);
            abrirUnicoProducto(escenario);
            pulsarId(R.id.edit);
            esperar(escenario, a -> a.findViewById(R.id.submit) != null && !a.vm.estado().ocupado);
            escribir(R.id.name, "", false);
            pulsarId(R.id.submit);
            onView(withText(R.string.invalid_input)).check(matches(isDisplayed()));
            escribir(R.id.name, "Cuaderno actualizado", false);
            pulsarId(R.id.submit);
            esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.PRODUCTO &&
                    !a.vm.estado().ocupado && !a.vm.estado().cargaCatalogo &&
                    a.vm.estado().producto() != null && a.vm.estado().producto().nombre.equals("Cuaderno actualizado"));
            onView(withText("Cuaderno actualizado")).check(matches(isDisplayed()));
            volver();
            abrirGestion(escenario);
            pulsarFila("Papelería de prueba");
            pulsarDialogo(R.string.edit_category);
            escribir(R.id.name, "", true);
            pulsarDialogo(R.string.save);
            onView(withText(R.string.invalid_input)).inRoot(isDialog()).check(matches(isDisplayed()));
            escribir(R.id.name, "Papelería actualizada", true);
            pulsarDialogo(R.string.save);
            esperar(escenario, a -> !a.vm.estado().ocupado && !a.vm.estado().cargaCatalogo);
            volver();
            abrirGestion(escenario);
            pulsarFila("Papelería actualizada");
            pulsarDialogo(R.string.deactivate);
            pulsarDialogo(R.string.deactivate);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().error != null);
            onView(withText(R.string.category_has_products)).check(matches(isDisplayed()));
            informar("CATÁLOGO: guardó ambos cambios, validó nombres vacíos y rechazó desactivar una categoría con productos activos");

            volver();
            abrirUnicoProducto(escenario);
            onView(withText("Cuaderno actualizado")).check(matches(isDisplayed()));
            pulsarId(R.id.change_state);
            pulsarDialogo(R.string.deactivate);
            esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.CATALOGO &&
                    !a.vm.estado().cargaCatalogo && a.vm.estado().copia.productos.isEmpty());
            onView(withText(R.string.empty_catalog)).check(matches(isDisplayed()));
            abrirGestion(escenario);
            pulsarFila("Papelería actualizada");
            pulsarDialogo(R.string.deactivate);
            pulsarDialogo(R.string.deactivate);
            esperar(escenario, a -> !a.vm.estado().ocupado && !a.vm.estado().cargaCatalogo);
            pulsarFila("Papelería actualizada");
            pulsarDialogo(R.string.activate);
            pulsarDialogo(R.string.activate);
            esperar(escenario, a -> !a.vm.estado().ocupado && !a.vm.estado().cargaCatalogo);
            pulsarFila("Cuaderno actualizado");
            pulsarDialogo(R.string.activate);
            esperar(escenario, a -> !a.vm.estado().ocupado && !a.vm.estado().cargaCatalogo);
            volver();
            abrirUnicoProducto(escenario);
            onView(withText("Cuaderno actualizado")).check(matches(isDisplayed()));
            informar("CATÁLOGO: desactivó y reactivó categoría y producto; el producto reapareció con el nombre actualizado");

            iniciarCaso(escenario, "consulta");
            abrirUnicoProducto(escenario);
            onView(withId(R.id.edit)).check(matches(withEffectiveVisibility(Visibility.GONE)));
            onView(withId(R.id.change_state)).check(matches(withEffectiveVisibility(Visibility.GONE)));
            onView(withId(R.id.images)).check(matches(withEffectiveVisibility(Visibility.GONE)));
            volver();
            pulsarId(R.id.category);
            onView(withText(R.string.manage_catalog)).inRoot(isDialog()).check(doesNotExist());
            pulsarDialogo(R.string.cancel);
            informar("CONSULTA: sin controles de edición, desactivación, imágenes ni gestión del catálogo");
        }
    }

    private static void exigirVarianteAislada() {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("pendientesLocal")));
        assertTrue(BuildConfig.AUTENTICACION_LOCAL);
        assertTrue(InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageName().endsWith(".pruebas"));
        assertEquals("http://127.0.0.1:5045/", BASE);
    }

    private String prepararNegocio(JSONObject... roles) throws Exception {
        reiniciarDatosDeMatriz();
        String propietario = registrar("propietario", false);
        var configuracion = new JSONArray();
        for (JSONObject rol : roles) configuracion.put(rol);
        post(propietario, "configuracion/inicial", obj("nombreComercial", "Tienda aislada",
                "celular", "987654321", "roles", configuracion), 201);
        return propietario;
    }

    private static void iniciarCaso(ActivityScenario<MainActivity> escenario, String cuenta) {
        esperar(escenario, a -> !a.vm.estado().ocupado);
        escenario.onActivity(a -> a.vm.cerrar());
        entrar(escenario, cuenta);
        esperar(escenario, a -> a.vm.estado().acceso != null && a.vm.estado().acceso.activo() && !a.vm.estado().ocupado);
    }

    private static void abrirUnicoProducto(ActivityScenario<MainActivity> escenario) {
        esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.CATALOGO &&
                !a.vm.estado().cargaCatalogo &&
                a.<RecyclerView>findViewById(R.id.products).findViewHolderForAdapterPosition(0) != null);
        escenario.onActivity(a -> {
            RecyclerView lista = a.findViewById(R.id.products);
            assertEquals(1, lista.getAdapter().getItemCount());
            assertTrue(lista.findViewHolderForAdapterPosition(0).itemView.performClick());
        });
        esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.PRODUCTO && !a.vm.estado().ocupado);
    }

    private static void abrirGestion(ActivityScenario<MainActivity> escenario) {
        pulsarId(R.id.category);
        pulsarDialogo(R.string.manage_catalog);
        esperar(escenario, a -> a.vm.estado().gestion != null && !a.vm.estado().ocupado);
    }

    private static void pulsarId(int id) {
        onView(withId(id)).check(MatrizMovilTest::pulsar);
    }

    private static void pulsarDialogo(int texto) {
        onView(withText(texto)).inRoot(isDialog()).check(MatrizMovilTest::pulsarOpcion);
    }

    private static void pulsarOpcion(android.view.View control, androidx.test.espresso.NoMatchingViewException error) {
        if (error != null) throw error;
        if (control.isClickable()) {
            pulsar(control, null);
            return;
        }
        for (var padre = control.getParent(); padre != null; padre = padre.getParent()) {
            if (padre instanceof android.widget.AdapterView<?>) {
                var lista = (android.widget.AdapterView<?>) padre;
                int posicion = lista.getPositionForView(control);
                assertTrue(posicion >= 0);
                assertTrue(lista.performItemClick(control, posicion, lista.getItemIdAtPosition(posicion)));
                return;
            }
        }
        fail("El texto no pertenece a un control interactivo");
    }

    private static void pulsarIdDialogo(int id) {
        onView(withId(id)).inRoot(isDialog()).check(MatrizMovilTest::pulsar);
    }

    private static void pulsarFila(String texto) {
        onView(withText(texto)).check((control, error) -> {
            if (error != null) throw error;
            pulsar((android.view.View) control.getParent(), null);
        });
    }

    private static void escribir(int id, String texto, boolean dialogo) {
        org.hamcrest.Matcher<android.view.View> matcher = withId(id);
        if (id == R.id.name && !dialogo)
            matcher = org.hamcrest.Matchers.allOf(matcher,
                    org.hamcrest.Matchers.not(isDescendantOfA(withId(R.id.attributes))));
        var interaccion = onView(matcher);
        if (dialogo) interaccion = interaccion.inRoot(isDialog());
        interaccion.check((control, error) -> {
            if (error != null) throw error;
            ((EditText) control).setText(texto);
        });
    }

    private static void volver() {
        onView(withContentDescription(R.string.back)).check(MatrizMovilTest::pulsar);
    }

    @Test public void releaseSincronizaUnAbastecimientoUnaSolaVez() throws Exception {
        var argumentos = InstrumentationRegistry.getArguments();
        Assume.assumeTrue("true".equals(argumentos.getString("probarRelease")));
        assertTrue(BuildConfig.APPLICATION_ID.endsWith(".releasepruebas"));
        assertFalse(BuildConfig.DEBUG);
        assertFalse(BuildConfig.MODO_LOCAL);
        assertFalse(BuildConfig.AUTENTICACION_LOCAL);
        assertTrue(BASE.startsWith("https://"));
        String sku = "REL-" + Long.toString(System.currentTimeMillis(), 36).toUpperCase(java.util.Locale.ROOT);
        long[] movimiento = {0};
        esperarConexion(true);
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            prepararProductoRelease(escenario, sku);
            abrirProductoRelease(escenario, sku);
            escenario.onActivity(a -> assertEquals(Integer.valueOf(5), a.vm.estado().producto().stockConfirmado));
            informar("RELEASE: cuenta activa, API HTTPS disponible y stock inicial de 5");
            avisarAlAnfitrion("desconectar");
            esperarConexion(false);
            escenario.onActivity(a -> a.vm.refrescar());
            esperar(escenario, 30_000, a -> !a.vm.estado().enLinea && !a.vm.estado().cargaCatalogo);
            pulsarId(R.id.register);
            escribir(R.id.quantity, "2", false);
            onView(withText(R.string.save_device)).check(MatrizMovilTest::pulsar);
            esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.RESULTADO &&
                    a.vm.estado().intento() != null);
            onView(withText(R.string.pending_send)).check(matches(isDisplayed()));
            escenario.onActivity(a -> assertEquals(Integer.valueOf(5), a.vm.estado().producto().stockConfirmado));
            informar("RELEASE sin API: abastecimiento de 2 pendiente y stock confirmado de 5");

            avisarAlAnfitrion("reconectar");
            esperarConexion(true);
            esperar(escenario, 75_000, a -> {
                var e = a.vm.estado();
                return e.intento() != null && e.intento().idMovimiento > 0 &&
                        Integer.valueOf(7).equals(e.producto().stockConfirmado);
            });
            onView(withText(R.string.confirmed)).check(matches(isDisplayed()));
            escenario.onActivity(a -> movimiento[0] = a.vm.estado().intento().idMovimiento);
        }
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            abrirProductoRelease(escenario, sku);
            escenario.onActivity(a -> assertEquals(Integer.valueOf(7), a.vm.estado().producto().stockConfirmado));
            pulsarId(R.id.history);
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().confirmados != null);
            escenario.onActivity(a -> {
                assertEquals(2, a.vm.estado().confirmados.size());
                assertEquals(1, a.vm.estado().confirmados.stream().filter(m -> m.idMovimiento == movimiento[0]).count());
            });
            informar("RELEASE reconectada: stock 7 tras reabrir y un solo abastecimiento confirmado");
        }
    }

    private static void prepararProductoRelease(ActivityScenario<MainActivity> escenario, String sku) {
        esperar(escenario, 25_000, a -> a.vm.estado().acceso != null && a.vm.estado().acceso.activo()
                && !a.vm.estado().ocupado && a.vm.estado().enLinea);
        irPorMenu(R.id.inventory);
        esperar(escenario, a -> !a.vm.estado().cargaCatalogo && a.findViewById(R.id.create_product).isShown());
        pulsarId(R.id.category);
        onView(withContentDescription(R.string.add_category)).inRoot(isDialog()).check(MatrizMovilTest::pulsar);
        String categoria = "Prueba " + sku.replace('-', ' ');
        escribir(R.id.name, categoria, true);
        pulsarDialogo(R.string.save);
        esperar(escenario, a -> !a.vm.estado().ocupado && !a.vm.estado().cargaCatalogo);
        pulsarId(R.id.create_product);
        esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.NUEVO && !a.vm.estado().ocupado);
        escenario.onActivity(a -> {
            var categoriaCampo = a.<EditText>findViewById(R.id.category);
            var skuCampo = a.<EditText>findViewById(R.id.sku);
            assertEquals("Categoría y SKU deben usar la misma alineación inicial",
                    skuCampo.getCompoundPaddingStart(), categoriaCampo.getCompoundPaddingStart());
            assertEquals(android.view.Gravity.START, categoriaCampo.getGravity() & android.view.Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK);
        });
        seleccionarOpcion(R.id.category, categoria);
        escribir(R.id.sku, sku, false);
        escribir(R.id.name, "Cuaderno de prueba", false);
        escribir(R.id.price, "4.50", false);
        pulsarId(R.id.submit);
        esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.CATALOGO && !a.vm.estado().cargaCatalogo);
        escribir(R.id.search, sku, false);
        abrirUnicoProducto(escenario);
        pulsarId(R.id.register);
        escribir(R.id.quantity, "5", false);
        pulsarId(R.id.submit);
        esperar(escenario, 45_000, a -> a.vm.estado().intento() != null && a.vm.estado().intento().idMovimiento > 0 &&
                Integer.valueOf(5).equals(a.vm.estado().producto().stockConfirmado));
        pulsarId(R.id.back);
        volver();
    }

    private static void seleccionarOpcion(int selector, String texto) {
        onView(withId(selector)).check((control, error) -> {
            if (error != null) throw error;
            ((AutoCompleteTextView) control).showDropDown();
        });
        onView(withText(texto)).inRoot(androidx.test.espresso.matcher.RootMatchers.isPlatformPopup())
                .check(MatrizMovilTest::pulsarOpcion);
    }

    private static void abrirProductoRelease(ActivityScenario<MainActivity> escenario, String sku) {
        esperar(escenario, 25_000, a -> a.vm.estado().acceso != null && a.vm.estado().acceso.activo()
                && !a.vm.estado().ocupado && a.vm.estado().enLinea);
        irPorMenu(R.id.inventory);
        escribir(R.id.search, sku, false);
        abrirUnicoProducto(escenario);
    }

    @Test public void sincronizaSinConexionYAbrePdfDesdeReportes() throws Exception {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("probarConexionYPdf")));
        assertTrue(BuildConfig.AUTENTICACION_LOCAL);
        assertTrue(InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageName().endsWith(".pruebas"));
        assertEquals("http://127.0.0.1:5045/", BASE);
        reiniciarDatosDeMatriz();
        String propietario = registrar("propietario", false);
        var permisos = new JSONArray(solicitud(propietario, "GET", "configuracion/inicial/roles", null, 200))
                .getJSONObject(0).getJSONArray("permisos");
        post(propietario, "configuracion/inicial", obj("nombreComercial", "Tienda aislada", "celular", "987654321",
                "roles", new JSONArray().put(obj("codigo", "ADMINISTRADOR", "permisos", permisos))), 201);
        int categoria = post(propietario, "categorias", obj("nombre", "Papelería"), 201).getInt("idCategoria");
        long producto = post(propietario, "productos", obj("idCategoria", categoria, "sku", "OFFLINE-1",
                "nombre", "Cuaderno de prueba", "precioVenta", 4.50), 201).getLong("idProducto");
        post(propietario, "movimientos", obj("idOperacionMovil", UUID.randomUUID().toString(), "idProducto", producto,
                "codigoConcepto", "ENTRADA_INICIAL", "cantidad", 5), 201);

        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            esperar(escenario, a -> !a.vm.estado().ocupado);
            escenario.onActivity(a -> a.vm.cerrar());
            entrar(escenario, "propietario");
            esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.DASHBOARD &&
                    !a.vm.estado().ocupado);
            onView(org.hamcrest.Matchers.allOf(withId(R.id.inventory),
                    org.hamcrest.Matchers.not(isDescendantOfA(withId(R.id.navigation)))))
                    .perform(androidx.test.espresso.action.ViewActions.scrollTo()).check(MatrizMovilTest::pulsar);
            esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.CATALOGO &&
                    !a.vm.estado().cargaCatalogo);
            avisarAlAnfitrion("desconectar");
            esperarConexion(false);
            escenario.onActivity(a -> a.vm.refrescar());
            esperar(escenario, 30_000, a -> !a.vm.estado().enLinea && !a.vm.estado().cargaCatalogo);
            esperar(escenario, a -> a.<RecyclerView>findViewById(R.id.products).findViewHolderForAdapterPosition(0) != null);
            escenario.onActivity(a -> assertTrue(a.<RecyclerView>findViewById(R.id.products)
                    .findViewHolderForAdapterPosition(0).itemView.performClick()));
            onView(withId(R.id.register)).check(matches(isDisplayed())).check(MatrizMovilTest::pulsar);
            onView(withId(R.id.quantity)).check((control, error) -> {
                if (error != null) throw error;
                ((EditText) control).setText("2");
            });
            onView(withText(R.string.save_device)).check(MatrizMovilTest::pulsar);
            esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.RESULTADO &&
                    a.vm.estado().intento() != null);
            onView(withText(R.string.pending_send)).check(matches(isDisplayed()));
            String[] uuid = {null};
            escenario.onActivity(a -> {
                assertEquals(Integer.valueOf(5), a.vm.estado().producto().stockConfirmado);
                uuid[0] = a.vm.estado().operacion;
            });
            avisarAlAnfitrion("reconectar");
            esperarConexion(true);
            esperar(escenario, 75_000, a -> {
                var estado = a.vm.estado();
                return estado.intento() != null && estado.intento().idMovimiento > 0 &&
                        Integer.valueOf(7).equals(estado.producto().stockConfirmado);
            });
            onView(withText(R.string.confirmed)).check(matches(isDisplayed()));
            get(propietario, "movimientos/operaciones/" + uuid[0], 200);
            assertEquals(2, get(propietario, "productos/" + producto + "/movimientos", 200)
                    .getJSONArray("movimientos").length());
            informar("OFFLINE: stock confirmado 5 -> 7; exactamente un abastecimiento sincronizado");

            escenario.onActivity(a -> a.vm.refrescar());
            esperar(escenario, 30_000, a -> a.vm.estado().enLinea &&
                    (!a.vm.estado().cargaCatalogo || a.vm.estado().pantalla != InventarioViewModel.Pantalla.CATALOGO));
            onView(withId(R.id.back)).check(MatrizMovilTest::pulsar);
            onView(withContentDescription(R.string.back)).check(MatrizMovilTest::pulsar);
            irPorMenu(R.id.reports);
            esperar(escenario, a -> a.findViewById(R.id.export_pdf) != null && a.findViewById(R.id.export_pdf).isEnabled());
            onView(withId(R.id.export_pdf)).check(MatrizMovilTest::pulsar);
            esperarVisorPdf("OFFLINE-1 Cuaderno de prueba 7");
        }
        assertTrue(post(propietario, "depuracion/reinicio", obj(), 200).getBoolean("reiniciado"));
    }

    private static void avisarAlAnfitrion(String fase) {
        var datos = new android.os.Bundle();
        datos.putString("njh_conexion", fase);
        InstrumentationRegistry.getInstrumentation().sendStatus(2, datos);
    }

    private static void informar(String mensaje) {
        var datos = new android.os.Bundle();
        datos.putString("njh_resultado", mensaje);
        InstrumentationRegistry.getInstrumentation().sendStatus(2, datos);
    }

    private static void esperarConexion(boolean disponible) throws java.io.IOException {
        long limite = SystemClock.elapsedRealtime() + 20_000;
        do {
            var prueba = (java.net.HttpURLConnection) new java.net.URL(
                    BASE + "api/v1/configuracion/inicial/estado").openConnection();
            prueba.setConnectTimeout(750);
            prueba.setReadTimeout(750);
            prueba.setRequestProperty("Connection", "close");
            try {
                if (disponible && prueba.getResponseCode() == 200) return;
                if (!disponible) prueba.getResponseCode();
            } catch (java.io.IOException e) {
                if (!disponible) return;
            } finally {
                prueba.disconnect();
            }
            SystemClock.sleep(100);
        } while (SystemClock.elapsedRealtime() < limite);
        fail("El anfitrión no cambió la conexión de la API de prueba");
    }

    private static void esperarVisorPdf(String fila) {
        var automatizacion = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        long limite = SystemClock.elapsedRealtime() + 20_000;
        do {
            var raiz = automatizacion.getRootInActiveWindow();
            if (raiz != null && !BuildConfig.APPLICATION_ID.contentEquals(raiz.getPackageName()) &&
                    contieneFilaPdf(raiz, fila)) {
                informar("PDF: documento visible en " + raiz.getPackageName() + "; " + fila);
                automatizacion.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
                return;
            }
            SystemClock.sleep(150);
        } while (SystemClock.elapsedRealtime() < limite);
        fail("No se encontró el documento en el visor del teléfono");
    }

    private static boolean contieneFilaPdf(android.view.accessibility.AccessibilityNodeInfo nodo, String fila) {
        String texto = String.valueOf(nodo.getText()) + " " + nodo.getContentDescription();
        if (texto.contains(fila)) return true;
        for (int i = 0; i < nodo.getChildCount(); i++) {
            var hijo = nodo.getChild(i);
            if (hijo != null && contieneFilaPdf(hijo, fila)) return true;
        }
        return false;
    }

    @Test public void rolesFlujoComercialYArchivosEnLaApiAislada() throws Exception {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("matrizLocal")));
        assertTrue(BuildConfig.AUTENTICACION_LOCAL);
        assertTrue(InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageName().endsWith(".pruebas"));
        assertEquals("http://127.0.0.1:5045/", BASE);
        reiniciarDatosDeMatriz();

        String propietario = registrar("propietario", false);
        var permisos = new JSONArray(solicitud(propietario, "GET", "configuracion/inicial/roles", null, 200))
                .getJSONObject(0).getJSONArray("permisos");
        post(propietario, "configuracion/inicial", obj("nombreComercial", "Tienda aislada", "celular", "987654321",
                "roles", new JSONArray()
                        .put(obj("codigo", "ADMINISTRADOR", "permisos", permisos))
                        .put(rol("ALMACEN", "CATALOGO.CONSULTAR", "INVENTARIO.CONSULTAR_STOCK", "CATEGORIA.CREAR",
                                "PRODUCTO.CREAR", "INVENTARIO.REGISTRAR_ENTRADA_INICIAL", "KARDEX.CONSULTAR_TODOS"))
                        .put(rol("VENDEDOR", "CATALOGO.CONSULTAR", "INVENTARIO.CONSULTAR_STOCK",
                                "VENTAS.REGISTRAR_SALIDA", "KARDEX.CONSULTAR_PROPIO"))
                        .put(rol("CONSULTA", "CATALOGO.CONSULTAR"))), 201);
        String admin = registrar("admin", true), almacen = registrar("almacen", true), vendedor = registrar("vendedor", true);
        String consulta = registrar("consulta", true), rechazado = registrar("rechazado", true);
        assertEquals("PENDIENTE", get(admin, "me", 200).getString("estado"));
        get(admin, "catalogo", 403);
        post(propietario, "usuarios/2/estado", obj("accion", "APROBAR", "rol", "ADMINISTRADOR"), 200);
        post(admin, "usuarios/3/estado", obj("accion", "APROBAR", "rol", "ALMACEN"), 200);
        post(admin, "usuarios/4/estado", obj("accion", "APROBAR", "rol", "VENDEDOR"), 200);
        post(admin, "usuarios/5/estado", obj("accion", "APROBAR", "rol", "CONSULTA"), 200);
        post(admin, "usuarios/6/estado", obj("accion", "RECHAZAR"), 200);
        assertEquals("RECHAZADO", get(rechazado, "me", 200).getString("estado"));
        get(rechazado, "catalogo", 403);
        post(admin, "usuarios/1/estado", obj("accion", "SUSPENDER"), 403);
        post(propietario, "usuarios/4/estado", obj("accion", "SUSPENDER"), 200);
        get(vendedor, "catalogo", 403);
        post(propietario, "usuarios/4/estado", obj("accion", "REACTIVAR", "rol", "VENDEDOR"), 200);
        get(vendedor, "catalogo", 200);
        get(almacen, "reportes/stock", 403);
        get(vendedor, "auditoria", 403);
        get(consulta, "ventas/metodos-pago", 403);
        assertEquals(5, new JSONArray(solicitud(admin, "GET", "usuarios", null, 200)).length());
        post(admin, "depuracion/reinicio", obj(), 403);
        var conStock = cuerpo(obj("permisos", new JSONArray(List.of("CATALOGO.CONSULTAR", "INVENTARIO.CONSULTAR_STOCK"))));
        solicitud(admin, "PUT", "roles/CONSULTA/permisos", conStock, 403);
        solicitud(propietario, "PUT", "roles/CONSULTA/permisos", conStock, 200);
        assertTrue(get(consulta, "me", 200).getJSONArray("permisos").toString().contains("INVENTARIO.CONSULTAR_STOCK"));
        solicitud(propietario, "PUT", "roles/CONSULTA/permisos",
                cuerpo(obj("permisos", new JSONArray(List.of("CATALOGO.CONSULTAR")))), 200);
        get(admin, "dashboard", 200);
        solicitud(admin, "PUT", "negocio", cuerpo(obj("nombreComercial", "Tienda aislada", "celular", "987654321",
                "latitud", -12.046374, "longitud", -77.042793)), 200);
        assertEquals(-12.046374, get(admin, "negocio", 200).getDouble("latitud"), 0.000001);

        post(vendedor, "categorias", obj("nombre", "Sin permiso"), 403);
        int categoria = post(almacen, "categorias", obj("nombre", "Papelería"), 201).getInt("idCategoria");
        int atributo = post(admin, "atributos", obj("nombre", "Color", "tipoDato", "CADENA"), 201).getInt("idAtributo");
        solicitud(admin, "PUT", "categorias/" + categoria + "/atributos/" + atributo, cuerpo(obj("obligatorio", true)), 200);
        var alta = obj("idCategoria", categoria, "sku", "MATRIZ-1", "nombre", "Cuaderno", "precioVenta", 12.50);
        post(almacen, "productos", alta, 400);
        alta.put("atributos", new JSONArray().put(obj("idAtributo", atributo, "valor", "Azul")));
        int producto = post(almacen, "productos", alta, 201).getInt("idProducto");
        post(almacen, "productos", alta, 409);
        assertEquals("Azul", get(admin, "productos/" + producto + "/detalle", 200).getJSONArray("atributos")
                .getJSONObject(0).getString("valor"));
        assertFalse(get(consulta, "catalogo", 200).getJSONArray("productos").getJSONObject(0).has("stockConfirmado"));
        String operacion = UUID.randomUUID().toString();
        var entrada = obj("idOperacionMovil", operacion, "idProducto", producto,
                "codigoConcepto", "ENTRADA_INICIAL", "cantidad", 5);
        long movimiento = post(almacen, "movimientos", entrada, 201).getLong("idMovimiento");
        assertEquals(movimiento, post(almacen, "movimientos", entrada, 200).getLong("idMovimiento"));
        get(almacen, "movimientos/operaciones/" + operacion, 403);
        get(vendedor, "movimientos/operaciones/" + operacion, 404);
        assertEquals(1, get(almacen, "productos/" + producto + "/movimientos", 200)
                .getJSONArray("movimientos").length());

        var pedido = obj("claveIdempotencia", UUID.randomUUID().toString(), "idMetodoPago", 1, "lineas",
                new JSONArray().put(obj("idProducto", producto, "cantidad", 2)));
        post(almacen, "ventas", pedido, 403);
        post(vendedor, "ventas", obj("claveIdempotencia", UUID.randomUUID().toString(), "idMetodoPago", 1,
                "lineas", new JSONArray().put(obj("idProducto", producto, "cantidad", 6))), 409);
        int venta = post(vendedor, "ventas", pedido, 201).getInt("idVenta");
        assertEquals(venta, post(vendedor, "ventas", pedido, 200).getInt("idVenta"));
        assertEquals(3, get(admin, "catalogo", 200).getJSONArray("productos").getJSONObject(0).getInt("stockConfirmado"));
        post(propietario, "ventas/" + venta + "/anulacion", obj("motivo", "Prueba de anulación"), 200);
        assertEquals(5, get(admin, "catalogo", 200).getJSONArray("productos").getJSONObject(0).getInt("stockConfirmado"));
        get(admin, "reportes/stock", 200);
        get(admin, "reportes/movimientos", 200);
        solicitud(admin, "GET", "auditoria", null, 200);
        int reporte = post(admin, "reportes/pdf", obj("idSolicitud", UUID.randomUUID().toString(),
                "tipoReporte", "STOCK"), 201).getInt("idReportePdf");
        String pdf = get(admin, "reportes/pdf/" + reporte + "/url", 200).getString("url");
        assertTrue(new String(descargar(pdf), java.nio.charset.StandardCharsets.US_ASCII).startsWith("%PDF-"));

        byte[] png = android.util.Base64.decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X3XcAAAAASUVORK5CYII=", 0);
        var foto = new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("idCarga", UUID.randomUUID().toString())
                .addFormDataPart("archivo", "prueba.png", RequestBody.create(png, MediaType.get("image/png"))).build();
        String imagenes = "productos/" + producto + "/imagenes";
        solicitud(vendedor, "POST", imagenes, foto, 403);
        int imagen = new JSONObject(solicitud(admin, "POST", imagenes, foto, 201)).getInt("idImagen");
        assertArrayEquals(png, descargar(get(admin, imagenes + "/" + imagen + "/url", 200).getString("url")));
        solicitud(admin, "DELETE", imagenes + "/" + imagen, null, 200);

        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            esperar(escenario, a -> !a.vm.estado().ocupado);
            escenario.onActivity(a -> a.vm.cerrar());
            comprobarMenu(escenario, "admin", "ADMINISTRADOR",
                    List.of("DASHBOARD", "VENTAS", "INVENTARIO", "REPORTES", "USUARIOS", "AUDITORIA", "CONFIGURACION"),
                    R.id.dashboard, R.id.sales, R.id.inventory, R.id.reports, R.id.users, R.id.audit, R.id.settings);
            escenario.onActivity(a -> a.vm.cerrar());
            comprobarMenu(escenario, "almacen", "ALMACEN", List.of("INVENTARIO"), R.id.inventory);
            comprobarCatalogo(escenario, true);
            String categorias = solicitud(almacen, "GET", "categorias", null, 200);
            assertTrue(categorias.contains("Accesorios de prueba"));
            escenario.onActivity(a -> a.vm.cerrar());
            comprobarMenu(escenario, "vendedor", "VENDEDOR", List.of("VENTAS", "INVENTARIO"), R.id.sales, R.id.inventory);
            abrirVentas(escenario);
            vender(escenario);
            assertEquals(4, get(admin, "catalogo", 200).getJSONArray("productos").getJSONObject(0).getInt("stockConfirmado"));
            escenario.onActivity(a -> a.vm.cerrar());
            comprobarMenu(escenario, "consulta", "CONSULTA", List.of("INVENTARIO"), R.id.inventory);
            comprobarCatalogo(escenario, false);
            escenario.onActivity(a -> a.vm.cerrar());
            entrar(escenario, "rechazado");
            esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.ESTADO &&
                    a.vm.estado().acceso != null && "RECHAZADO".equals(a.vm.estado().acceso.estado));
            assertTrue(post(propietario, "depuracion/reinicio", obj(), 200).getBoolean("reiniciado"));
        }
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().pantalla == InventarioViewModel.Pantalla.PROPIETARIO);
            escenario.onActivity(a -> {
                assertFalse("Una cuenta local borrada debe volver al registro inicial", a.vm.estado().retomando);
                assertNull(a.vm.estado().acceso);
            });
        }
    }

    private void reiniciarDatosDeMatriz() throws Exception {
        if (!"REGISTRO_HABILITADO".equals(get(null, "configuracion/inicial/estado", 200).getString("estado"))) {
            String anterior = post(null, "local/sesion", obj("correo", "propietario@example.test", "clave", CLAVE),
                    200).getString("accessToken");
            assertTrue(post(anterior, "depuracion/reinicio", obj(), 200).getBoolean("reiniciado"));
        }
        assertEquals("REGISTRO_HABILITADO", get(null, "configuracion/inicial/estado", 200).getString("estado"));
    }

    private static void comprobarMenu(ActivityScenario<MainActivity> escenario, String cuenta, String rol,
                                      List<String> esperado, int... idsMenu) {
        entrar(escenario, cuenta);
        esperar(escenario, a -> a.vm.estado().acceso != null && a.vm.estado().acceso.activo());
        escenario.onActivity(a -> {
            assertEquals(List.of(rol), a.vm.estado().acceso.roles);
            var destinos = new java.util.ArrayList<String>();
            a.vm.estado().acceso.opcionesMenu.forEach(opcion -> destinos.add(opcion.codigo));
            assertEquals(esperado, destinos);
            var menu = a.<com.google.android.material.navigation.NavigationView>findViewById(R.id.navigation).getMenu();
            var visibles = new java.util.ArrayList<Integer>();
            for (int i = 0; i < menu.size(); i++) {
                if (menu.getItem(i).isVisible()) visibles.add(menu.getItem(i).getItemId());
            }
            assertEquals(java.util.Arrays.stream(idsMenu).boxed().collect(java.util.stream.Collectors.toList()), visibles);
        });
    }

    private static void comprobarCatalogo(ActivityScenario<MainActivity> escenario, boolean puedeCrear) {
        esperar(escenario, a -> a.findViewById(R.id.category) != null && !a.vm.estado().cargaCatalogo &&
                a.<RecyclerView>findViewById(R.id.products).getAdapter().getItemCount() == 1);
        escenario.onActivity(a -> {
            assertEquals(puedeCrear, a.findViewById(R.id.create_product).isShown());
            assertEquals(1, a.<RecyclerView>findViewById(R.id.products).getAdapter().getItemCount());
            assertTrue(a.findViewById(R.id.category).performClick());
        });
        if (!puedeCrear) {
            onView(withContentDescription(R.string.add_category)).inRoot(isDialog())
                    .check(matches(withEffectiveVisibility(Visibility.GONE)));
            onView(withText(R.string.cancel)).inRoot(isDialog()).check(MatrizMovilTest::pulsar);
            return;
        }
        onView(withContentDescription(R.string.add_category)).inRoot(isDialog()).check(matches(isDisplayed()))
                .check(MatrizMovilTest::pulsar);
        onView(withText(R.string.save)).inRoot(isDialog()).check(MatrizMovilTest::pulsar);
        onView(withId(R.id.name)).inRoot(isDialog()).check((control, error) -> {
            if (error != null) throw error;
            ((EditText) control).setText("Accesorios de prueba");
        });
        onView(withText(R.string.save)).inRoot(isDialog()).check(MatrizMovilTest::pulsar);
        esperar(escenario, a -> !a.vm.estado().ocupado && a.vm.estado().error == null);
    }

    private static void abrirVentas(ActivityScenario<MainActivity> escenario) {
        irPorMenu(R.id.sales);
        esperar(escenario, a -> a.vm.estado().pantalla == InventarioViewModel.Pantalla.VENTAS &&
                a.findViewById(R.id.add) != null && a.findViewById(R.id.add).isEnabled() &&
                a.findViewById(R.id.submit).isEnabled());
    }

    private static void irPorMenu(int destino) {
        onView(withContentDescription(R.string.open_menu)).check(MatrizMovilTest::pulsar);
        onView(org.hamcrest.Matchers.allOf(withId(destino), isDescendantOfA(withId(R.id.navigation))))
                .check(MatrizMovilTest::pulsar);
    }

    private static void vender(ActivityScenario<MainActivity> escenario) {
        escenario.onActivity(a -> {
            var cantidad = a.<EditText>findViewById(R.id.quantity);
            seleccionarPrimeraOpcion(a.findViewById(R.id.product));
            cantidad.setText("0");
            assertTrue(a.findViewById(R.id.add).performClick());
            assertNotNull(a.<TextInputLayout>findViewById(R.id.quantity_field).getError());
            cantidad.setText("1");
            assertTrue(a.findViewById(R.id.add).performClick());
            assertTrue(a.findViewById(R.id.submit).performClick());
            assertTrue(a.findViewById(R.id.payment_error).isShown());
            seleccionarPrimerPago(a);
            assertTrue(a.findViewById(R.id.submit).performClick());
        });
        esperar(escenario, a -> a.findViewById(R.id.receipt).isShown() && a.vm.estado().ventaConfirmada != null);
        escenario.onActivity(a -> assertEquals(0, a.vm.estado().ventaConfirmada.total.compareTo(new java.math.BigDecimal("12.50"))));
        pulsarId(R.id.sale_actions);
        onView(withText(R.string.sale_show_detail)).check(MatrizMovilTest::pulsarOpcion);
        onView(withText(R.string.sale_lines)).inRoot(isDialog()).check(matches(isDisplayed()));
        pulsarDialogo(android.R.string.ok);
    }

    private static void seleccionarPrimerPago(MainActivity activity) {
        var opciones = activity.<android.view.ViewGroup>findViewById(R.id.payment_options);
        assertTrue(opciones.getChildCount() > 0);
        var opcion = (com.google.android.material.chip.Chip) opciones.getChildAt(0);
        opcion.performClick();
        assertTrue(opcion.isChecked());
        assertEquals(opcion.getTag(), activity.vm.estado().metodoPago);
    }

    private static void pulsar(android.view.View control, androidx.test.espresso.NoMatchingViewException error) {
        if (error != null) throw error;
        assertTrue(control + " debe estar habilitado", control.isEnabled());
        assertTrue(control + " no atendió la pulsación", control.performClick());
    }

    private static void seleccionarPrimeraOpcion(AutoCompleteTextView campo) {
        var opciones = campo.getAdapter();
        assertTrue(opciones.getCount() > 0);
        campo.setText(opciones.getItem(0).toString(), false);
        campo.getOnItemClickListener().onItemClick(null, null, 0, opciones.getItemId(0));
    }

    private static void entrar(ActivityScenario<MainActivity> escenario, String cuenta) {
        esperar(escenario, a -> a.findViewById(R.id.sign_in) != null && a.findViewById(R.id.sign_in).isShown()
                && a.findViewById(R.id.sign_in).isEnabled());
        escenario.onActivity(a -> {
            a.<EditText>findViewById(R.id.email).setText(cuenta + "@example.test");
            a.<EditText>findViewById(R.id.password).setText(CLAVE);
            assertTrue(a.findViewById(R.id.sign_in).performClick());
        });
    }

    private static void esperar(ActivityScenario<MainActivity> escenario, Predicate<MainActivity> condicion) {
        esperar(escenario, 12_000, condicion);
    }

    private static boolean tecladoVisible(MainActivity actividad) {
        var insets = androidx.core.view.ViewCompat.getRootWindowInsets(actividad.getWindow().getDecorView());
        return insets != null && insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime());
    }

    private static void esperar(ActivityScenario<MainActivity> escenario, int esperaMs, Predicate<MainActivity> condicion) {
        boolean[] listo = {false};
        String[] estado = {null};
        long limite = SystemClock.elapsedRealtime() + esperaMs;
        do {
            escenario.onActivity(a -> {
                listo[0] = condicion.test(a);
                estado[0] = a.vm.estado().pantalla + ", error=" + a.vm.estado().error +
                        ", enLinea=" + a.vm.estado().enLinea + ", cargaCatalogo=" + a.vm.estado().cargaCatalogo +
                        ", ocupado=" + a.vm.estado().ocupado + ", acceso=" + (a.vm.estado().acceso != null) +
                        ", vencida=" + a.vm.estado().sesionVencida;
            });
            if (!listo[0]) SystemClock.sleep(100);
        } while (!listo[0] && SystemClock.elapsedRealtime() < limite);
        assertTrue("No se alcanzó el estado esperado: " + estado[0], listo[0]);
    }

    private String registrar(String cuenta, boolean trabajador) throws Exception {
        return post(null, "local/registro", obj("correo", cuenta + "@example.test", "clave", CLAVE,
                "nombres", "Ana", "apellidos", "Pérez", "trabajador", trabajador), 200).getString("accessToken");
    }

    private JSONObject get(String token, String ruta, int estado) throws Exception {
        return new JSONObject(solicitud(token, "GET", ruta, null, estado));
    }

    private JSONObject post(String token, String ruta, JSONObject datos, int estado) throws Exception {
        return new JSONObject(solicitud(token, "POST", ruta, cuerpo(datos), estado));
    }

    private String solicitud(String token, String metodo, String ruta, RequestBody datos, int estado) throws Exception {
        var peticion = new Request.Builder().url(BASE + "api/v1/" + ruta)
                .header("Connection", "close").method(metodo, datos);
        if (token != null) peticion.header("Authorization", "Bearer " + token);
        try (var respuesta = http.newCall(peticion.build()).execute()) {
            String texto = respuesta.body() == null ? "" : respuesta.body().string();
            assertEquals(metodo + " " + ruta + (respuesta.code() == estado ? "" : ": " + texto), estado, respuesta.code());
            return texto;
        }
    }

    private byte[] descargar(String url) throws Exception {
        assertTrue("El enlace generado debe apuntar al puerto de la API aislada", url.startsWith(BASE + "api/v1/local/archivo?"));
        assertTrue(InventarioRepository.archivoAutorizado(okhttp3.HttpUrl.get(url)));
        try (var respuesta = http.newCall(new Request.Builder().url(url).build()).execute()) {
            assertEquals(200, respuesta.code());
            return respuesta.body().bytes();
        }
    }

    private static RequestBody cuerpo(JSONObject datos) { return RequestBody.create(datos.toString(), JSON); }
    private static JSONObject rol(String codigo, String... permisos) throws Exception {
        return obj("codigo", codigo, "permisos", new JSONArray(List.of(permisos)));
    }
    private static JSONObject obj(Object... pares) throws Exception {
        var json = new JSONObject();
        for (int i = 0; i < pares.length; i += 2) json.put((String) pares[i], pares[i + 1]);
        return json;
    }
}

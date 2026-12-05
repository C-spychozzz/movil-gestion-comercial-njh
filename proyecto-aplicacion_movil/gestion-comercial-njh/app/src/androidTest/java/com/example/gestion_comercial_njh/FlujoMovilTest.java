package com.example.gestion_comercial_njh;

import android.os.SystemClock;
import android.text.method.PasswordTransformationMethod;
import android.widget.EditText;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.example.gestion_comercial_njh.data.InventarioRepository;
import com.google.android.material.textfield.TextInputLayout;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Predicate;

import static com.example.gestion_comercial_njh.data.Contrato.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class FlujoMovilTest {
    @Test public void registroValidaSinMoverLaAccion() {
        try (var escenario = abrirRegistro()) {
            int[] posicion = new int[2];
            escenario.onActivity(a -> {
                a.findViewById(R.id.submit).getLocationOnScreen(posicion);
                a.findViewById(R.id.submit).performClick();
                for (int id : new int[]{R.id.given_names_field, R.id.family_names_field, R.id.email_field, R.id.password_field})
                    assertNotNull(campo(a, id).getError());
                texto(a, R.id.given_names, "Ana  María");
                texto(a, R.id.family_names, "Pérez2");
                texto(a, R.id.email, "correo");
                texto(a, R.id.password, "Prueba123");
            });
            esperar(escenario, a -> campo(a, R.id.given_names_field).getError() != null &&
                    campo(a, R.id.family_names_field).getError() != null &&
                    campo(a, R.id.email_field).getError() != null && campo(a, R.id.password_field).getError() != null);
            escenario.onActivity(a -> {
                int[] nueva = new int[2];
                a.findViewById(R.id.submit).getLocationOnScreen(nueva);
                assertArrayEquals(posicion, nueva);
                var clave = a.<EditText>findViewById(R.id.password);
                assertTrue(clave.getTransformationMethod() instanceof PasswordTransformationMethod);
                var ojo = campo(a, R.id.password_field).findViewById(com.google.android.material.R.id.text_input_end_icon);
                ojo.performClick();
                assertFalse(clave.getTransformationMethod() instanceof PasswordTransformationMethod);
                assertEquals("Prueba123", clave.getText().toString());
                ojo.performClick();
                assertTrue(clave.getTransformationMethod() instanceof PasswordTransformationMethod);
                texto(a, R.id.given_names, " Ana María ");
                texto(a, R.id.family_names, " De la Cruz ");
                texto(a, R.id.email, "ana@example.test");
                texto(a, R.id.password, "Prueba!123");
                validarAlSalir(a, R.id.given_names, R.id.family_names, R.id.email, R.id.password);
                assertEquals("Ana María", a.<EditText>findViewById(R.id.given_names).getText().toString());
            });
            esperar(escenario, a -> campo(a, R.id.given_names_field).getError() == null &&
                    campo(a, R.id.family_names_field).getError() == null &&
                    campo(a, R.id.email_field).getError() == null && campo(a, R.id.password_field).getError() == null);
        }
    }

    @Test public void rolesYNegocioRechazanCamposInvalidos() {
        try (var escenario = abrirRegistro()) {
            escenario.onActivity(a -> {
                a.vm.estado().roles = List.of(new Rol("", List.of(CATALOGO, STOCK)));
                a.vm.ir(InventarioViewModel.Pantalla.ROLES);
                a.findViewById(R.id.submit).performClick();
                assertEquals(InventarioViewModel.Pantalla.ROLES, a.vm.estado().pantalla);
                texto(a, R.id.role_name, "jefe de tienda");
                a.findViewById(R.id.add).performClick();
                assertNotNull(campo(a, R.id.role_field).getError());
                texto(a, R.id.role_name, "propietario");
                a.findViewById(R.id.add).performClick();
                assertNotNull(campo(a, R.id.role_field).getError());
                a.vm.estado().rolesIniciales.add(new Rol("ADMINISTRADOR", List.of(CATALOGO, STOCK)));
                a.findViewById(R.id.submit).performClick();
                assertEquals(InventarioViewModel.Pantalla.NEGOCIO_INICIAL, a.vm.estado().pantalla);
                texto(a, R.id.business, " ");
                texto(a, R.id.address, "Av. / 120");
                texto(a, R.id.phone, "999999999");
                a.findViewById(R.id.submit).performClick();
                for (int id : new int[]{R.id.business_field, R.id.address_field, R.id.phone_field})
                    assertNotNull(campo(a, id).getError());
                texto(a, R.id.business, "Papelería Ávila");
                texto(a, R.id.address, "Av. Perú 140-B");
                texto(a, R.id.phone, "987654321");
                validarAlSalir(a, R.id.business, R.id.address, R.id.phone);
            });
            esperar(escenario, a -> campo(a, R.id.business_field).getError() == null &&
                    campo(a, R.id.address_field).getError() == null && campo(a, R.id.phone_field).getError() == null);
        }
    }

    @Test public void ventasAbreElMenuSinPerderElBorrador() {
        try (var escenario = abrirRegistro()) {
            escenario.onActivity(a -> {
                var cuenta = new Acceso();
                cuenta.estado = "ACTIVO";
                cuenta.configuracionInicialCompleta = true;
                cuenta.roles = List.of("ADMINISTRADOR");
                cuenta.permisos = List.of("VENTAS.REGISTRAR_SALIDA", "REPORTES.CONSULTAR_STOCK");
                var ventas = new Opcion();
                ventas.codigo = "VENTAS";
                ventas.orden = 1;
                var reportes = new Opcion();
                reportes.codigo = "REPORTES";
                reportes.orden = 2;
                reportes.requiereConexion = true;
                cuenta.opcionesMenu = List.of(ventas, reportes);
                a.vm.estado().acceso = cuenta;
                a.vm.estado().destino = ventas.codigo;
                a.vm.estado().enLinea = true;
                a.vm.ir(InventarioViewModel.Pantalla.VENTAS);
                texto(a, R.id.quantity, "12");
                var cantidad = a.<EditText>findViewById(R.id.quantity);
                var barra = a.<androidx.appcompat.widget.Toolbar>findViewById(R.id.toolbar);
                assertEquals(a.getText(R.string.open_menu), barra.getNavigationContentDescription());
                for (int i = 0; i < barra.getChildCount(); i++) {
                    var control = barra.getChildAt(i);
                    if (a.getText(R.string.open_menu).equals(control.getContentDescription())) {
                        assertTrue(control.performClick());
                        break;
                    }
                }
                a.vm.estado().enLinea = false;
                a.vm.emitir();
                assertSame(cantidad, a.findViewById(R.id.quantity));
                assertEquals("12", cantidad.getText().toString());
                var menu = a.<com.google.android.material.navigation.NavigationView>findViewById(R.id.navigation).getMenu();
                assertEquals(a.getText(R.string.reports), menu.findItem(R.id.reports).getTitle());
                assertNull(menu.findItem(R.id.reports).getActionView());
            });
            esperar(escenario, a -> a.<androidx.drawerlayout.widget.DrawerLayout>findViewById(R.id.drawer)
                    .isDrawerOpen(androidx.core.view.GravityCompat.START));
        }
    }

    @Test public void catalogoOrdenaYBuscaPorSku() throws Exception {
        var constructor = InventarioRepository.Copia.class.getDeclaredConstructor(
                Acceso.class, List.class, List.class, String.class, Negocio.class);
        constructor.setAccessible(true);
        var copia = constructor.newInstance(null, List.of(producto(1, "Zeta"), producto(2, "Alfa")),
                List.of(), "2026-12-04T12:00:00Z", null);
        try (var escenario = abrirRegistro()) {
            escenario.onActivity(a -> {
                a.vm.estado().copia = copia;
                a.vm.estado().descendente = false;
                a.vm.ir(InventarioViewModel.Pantalla.CATALOGO);
            });
            esperar(escenario, a -> primeraFila(a, "Alfa", 2));
            escenario.onActivity(a -> {
                a.findViewById(R.id.order).performClick();
            });
            try {
                esperar(escenario, a -> primeraFila(a, "Zeta", 2));
                escenario.onActivity(a -> texto(a, R.id.search, "sku-2"));
                esperar(escenario, a -> primeraFila(a, "Alfa", 1));
            } finally {
                escenario.onActivity(a -> a.findViewById(R.id.order).performClick());
            }
        }
    }

    private static ActivityScenario<MainActivity> abrirRegistro() {
        var escenario = ActivityScenario.launch(MainActivity.class);
        try {
            boolean[] listo = {false};
            String[] detalle = {""};
            long limite = SystemClock.elapsedRealtime() + 30000;
            do {
                escenario.onActivity(a -> {
                    listo[0] = a.findViewById(R.id.given_names) != null;
                    if (!listo[0]) {
                        var e = a.vm.estado();
                        var acceso = a.findViewById(R.id.sign_in);
                        detalle[0] = e.pantalla + ", inicio=" + e.inicio + ", error=" + e.error +
                                ", signIn=" + (acceso != null && acceso.isShown());
                    }
                });
                if (!listo[0]) SystemClock.sleep(100);
            } while (!listo[0] && SystemClock.elapsedRealtime() < limite);
            assertTrue("No se abrió el formulario del propietario: " + detalle[0], listo[0]);
            return escenario;
        } catch (AssertionError e) {
            escenario.close();
            throw e;
        }
    }

    private static void esperar(ActivityScenario<MainActivity> escenario, Predicate<MainActivity> condicion) {
        boolean[] listo = {false};
        long limite = SystemClock.elapsedRealtime() + 8000;
        do {
            escenario.onActivity(a -> listo[0] = condicion.test(a));
            if (!listo[0]) SystemClock.sleep(80);
        } while (!listo[0] && SystemClock.elapsedRealtime() < limite);
        assertTrue("No se alcanzó el estado esperado de la pantalla", listo[0]);
    }

    private static TextInputLayout campo(MainActivity actividad, int id) { return actividad.findViewById(id); }
    private static void texto(MainActivity actividad, int id, String texto) {
        actividad.<EditText>findViewById(id).setText(texto);
    }

    private static void validarAlSalir(MainActivity actividad, int... ids) {
        for (int id : ids) {
            var input = actividad.<EditText>findViewById(id);
            input.requestFocus();
            input.clearFocus();
        }
    }

    private static Producto producto(long id, String nombre) {
        var p = new Producto();
        p.idProducto = id;
        p.nombre = nombre;
        p.sku = "SKU-" + id;
        p.categoria = new Categoria("Pruebas");
        p.categoria.idCategoria = 1;
        p.precioVenta = BigDecimal.ONE;
        p.activo = true;
        return p;
    }

    private static boolean primeraFila(MainActivity actividad, String nombre, int filas) {
        var lista = actividad.<RecyclerView>findViewById(R.id.products);
        var fila = lista.findViewHolderForAdapterPosition(0);
        return lista.getAdapter().getItemCount() == filas && fila != null &&
                nombre.contentEquals(fila.itemView.<TextView>findViewById(R.id.name).getText());
    }
}

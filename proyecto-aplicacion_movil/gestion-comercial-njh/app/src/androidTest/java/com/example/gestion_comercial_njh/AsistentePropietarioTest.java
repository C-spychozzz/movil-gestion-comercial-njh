package com.example.gestion_comercial_njh;

import android.os.SystemClock;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.textfield.TextInputLayout;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class AsistentePropietarioTest {
    @Test public void completaLaConfiguracionConLaSesionDelPropietario() {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments()
                .getString("completarAsistente")));
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            completarAsistente(escenario, true);
        }
    }

    static void completarAsistente(ActivityScenario<MainActivity> escenario, boolean probarValidaciones) {
        esperar(escenario, InventarioViewModel.Pantalla.ROLES);
        escenario.onActivity(a -> {
            assertTrue(a.vm.estado().acceso.esPropietarioInicial);
            if (probarValidaciones) {
                a.findViewById(R.id.submit).performClick();
                assertEquals(a.getText(R.string.role_required), a.<TextView>findViewById(R.id.status).getText());
            }
            a.<EditText>findViewById(R.id.role_name).setText("administrador");
            a.findViewById(R.id.add).performClick();
        });
        onView(withId(androidx.appcompat.R.id.select_dialog_listview)).inRoot(isDialog()).check((view, e) -> {
            if (e != null) throw e;
            var lista = (ListView) view;
            assertTrue(lista.getCount() > 0);
            assertEquals(0, lista.getCheckedItemCount());
        });
        if (probarValidaciones) {
            onView(withText(R.string.save)).inRoot(isDialog()).check(AsistentePropietarioTest::pulsar);
        }
        onView(withId(R.id.select_all)).inRoot(isDialog()).check(AsistentePropietarioTest::pulsar);
        onView(withId(androidx.appcompat.R.id.select_dialog_listview)).inRoot(isDialog()).check((view, e) -> {
            if (e != null) throw e;
            var lista = (ListView) view;
            assertEquals(lista.getCount(), lista.getCheckedItemCount());
        });
        onView(withText(R.string.save)).inRoot(isDialog()).check(AsistentePropietarioTest::pulsar);
        onView(withText("ADMINISTRADOR")).check(matches(isDisplayed()));
        onView(withId(R.id.submit)).check(AsistentePropietarioTest::pulsar);
        esperar(escenario, InventarioViewModel.Pantalla.NEGOCIO_INICIAL);
        escenario.onActivity(a -> {
            a.<EditText>findViewById(R.id.business).setText("Papelería de prueba NJH");
            a.<EditText>findViewById(R.id.address).setText("Av. Perú 140-B");
            if (probarValidaciones) {
                a.<EditText>findViewById(R.id.phone).setText("999999999");
                a.findViewById(R.id.submit).performClick();
                assertNotNull(a.<TextInputLayout>findViewById(R.id.phone_field).getError());
            }
            a.<EditText>findViewById(R.id.phone).setText("987654321");
            if (probarValidaciones) a.findViewById(R.id.back).performClick();
        });
        if (probarValidaciones) {
            onView(withText("ADMINISTRADOR")).check(matches(isDisplayed()));
            onView(withId(R.id.submit)).check(AsistentePropietarioTest::pulsar);
            escenario.onActivity(a -> {
                assertEquals("Papelería de prueba NJH", a.<EditText>findViewById(R.id.business).getText().toString());
                assertEquals("987654321", a.<EditText>findViewById(R.id.phone).getText().toString());
                a.findViewById(R.id.map).performClick();
            });
            onView(withId(R.id.map_container)).inRoot(isDialog()).check(matches(isDisplayed()));
            onView(withId(R.id.cancel)).inRoot(isDialog()).check(AsistentePropietarioTest::pulsar);
        }
        escenario.onActivity(a -> a.findViewById(R.id.submit).performClick());
        esperar(escenario, InventarioViewModel.Pantalla.COMPLETO);
        onView(withText(R.string.go_panel)).check(matches(isDisplayed())).check(AsistentePropietarioTest::pulsar);
        esperar(escenario, InventarioViewModel.Pantalla.DASHBOARD);
        escenario.onActivity(a -> {
            assertTrue(a.vm.estado().acceso.activo());
            assertTrue(a.vm.estado().acceso.permite("CATALOGO.CONSULTAR"));
        });
    }

    @Test public void panelReabreYNavegaSinPerderLaSesion() {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("revisarPanel")));
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            esperar(escenario, InventarioViewModel.Pantalla.DASHBOARD);
            if ("true".equals(InstrumentationRegistry.getArguments().getString("revisarImagotipo"))) {
                onView(withContentDescription(R.string.open_menu)).check(AsistentePropietarioTest::pulsar);
                onView(org.hamcrest.Matchers.allOf(withId(R.id.mark), isDescendantOfA(withId(R.id.navigation))))
                        .check((control, error) -> {
                            if (error != null) throw error;
                            var drawable = (android.graphics.drawable.BitmapDrawable)
                                    ((android.widget.ImageView) control).getDrawable();
                            assertNotNull("El panel debe conservar el imagotipo guardado", drawable);
                            var imagen = drawable.getBitmap();
                            assertTrue(imagen.getWidth() > 0 && imagen.getHeight() > 0);
                            assertFalse(imagen.getConfig() == android.graphics.Bitmap.Config.HARDWARE);
                        });
                onView(org.hamcrest.Matchers.allOf(withId(R.id.sales), isDescendantOfA(withId(R.id.navigation))))
                        .check(AsistentePropietarioTest::pulsar);
            } else {
                destino(R.id.sales);
            }
            esperar(escenario, InventarioViewModel.Pantalla.VENTAS);
            escenario.onActivity(a -> {
                assertNotNull(a.findViewById(R.id.quantity));
                assertTrue(a.vm.estado().acceso.activo());
            });
            destino(R.id.inventory);
            esperar(escenario, InventarioViewModel.Pantalla.CATALOGO);
            onView(withId(R.id.category)).check(matches(isDisplayed()));
            destino(R.id.settings);
            esperar(escenario, InventarioViewModel.Pantalla.PREFERENCIAS);
            onView(org.hamcrest.Matchers.allOf(withId(R.id.business), withText("Papelería de prueba NJH")))
                    .check(matches(isDisplayed()));
            destino(R.id.dashboard);
            esperar(escenario, InventarioViewModel.Pantalla.DASHBOARD);
        }
    }

    private static void destino(int id) {
        onView(withContentDescription(R.string.open_menu)).check(AsistentePropietarioTest::pulsar);
        onView(org.hamcrest.Matchers.allOf(withId(id), isDescendantOfA(withId(R.id.navigation))))
                .check(AsistentePropietarioTest::pulsar);
    }

    private static void pulsar(android.view.View vista, androidx.test.espresso.NoMatchingViewException error) {
        if (error != null) throw error;
        assertTrue(vista.isEnabled());
        assertTrue(vista.performClick());
    }

    private static void esperar(ActivityScenario<MainActivity> escenario, InventarioViewModel.Pantalla pantalla) {
        InventarioViewModel.Pantalla[] actual = {null};
        String[] error = {null};
        long limite = SystemClock.elapsedRealtime() + 12000;
        do {
            escenario.onActivity(a -> {
                actual[0] = a.vm.estado().pantalla;
                error[0] = a.vm.estado().error;
            });
            if (actual[0] != pantalla) SystemClock.sleep(100);
        } while (actual[0] != pantalla && SystemClock.elapsedRealtime() < limite);
        assertEquals("Error de la vista: " + error[0], pantalla, actual[0]);
    }
}

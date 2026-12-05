package com.example.gestion_comercial_njh;

import android.os.SystemClock;
import android.widget.EditText;
import androidx.appcompat.widget.Toolbar;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class TemaRegistroTest {
    @Test public void conservaLosCuatroCamposAlCambiarTema() {
        try (var escenario = ActivityScenario.launch(MainActivity.class)) {
            boolean[] listo = {false};
            long limite = SystemClock.elapsedRealtime() + 8000;
            while (!listo[0] && SystemClock.elapsedRealtime() < limite) {
                escenario.onActivity(a -> listo[0] = a.findViewById(R.id.given_names) != null);
                if (!listo[0]) SystemClock.sleep(100);
            }
            assertTrue("La API de prueba debe ofrecer el alta de propietario", listo[0]);
            int[] campos = {R.id.given_names, R.id.family_names, R.id.email, R.id.password};
            String[] valores = {"Ana María", "De la Cruz", "prueba@example.test", "Prueba!123"};
            int[] temaInicial = {0};
            escenario.onActivity(a -> {
                temaInicial[0] = a.getResources().getConfiguration().uiMode & 0x30;
                for (int i = 0; i < campos.length; i++) a.<EditText>findViewById(campos[i]).setText(valores[i]);
                var clave = a.<EditText>findViewById(R.id.password);
                assertFalse(clave.isSaveEnabled());
                clave.setSelection(4);
                cambiarTema(a);
            });
            try {
                escenario.onActivity(a -> {
                    assertNotEquals(temaInicial[0], a.getResources().getConfiguration().uiMode & 0x30);
                    for (int i = 0; i < campos.length; i++)
                        assertEquals(valores[i], a.<EditText>findViewById(campos[i]).getText().toString());
                    assertEquals(4, a.<EditText>findViewById(R.id.password).getSelectionStart());
                });
            } finally {
                escenario.onActivity(a -> {
                    if ((a.getResources().getConfiguration().uiMode & 0x30) != temaInicial[0]) cambiarTema(a);
                });
            }
        }
    }

    private static void cambiarTema(MainActivity actividad) {
        var barra = actividad.<Toolbar>findViewById(R.id.toolbar);
        var menu = (androidx.appcompat.view.menu.MenuBuilder) barra.getMenu();
        assertTrue(menu.performItemAction(menu.getItem(menu.size() - 1), 0));
    }
}

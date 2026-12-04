package com.example.gestion_comercial_njh;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.datastore.preferences.core.Preferences;
import androidx.datastore.preferences.core.PreferencesKeys;
import androidx.datastore.preferences.rxjava3.RxPreferenceDataStoreBuilder;
import androidx.datastore.rxjava3.RxDataStore;

import io.reactivex.rxjava3.core.Single;

final class Preferencias {
    private static RxDataStore<Preferences> store;
    private static final Preferences.Key<String> ORDEN = PreferencesKeys.stringKey("orden_catalogo");
    private final SharedPreferences apariencia;

    Preferencias(Context context) {
        apariencia = context.getSharedPreferences("njh_apariencia", Context.MODE_PRIVATE);
        if (store == null) store = new RxPreferenceDataStoreBuilder(context, "njh_preferencias").build();
    }

    int modoNocturno() {
        return apariencia.getBoolean("oscuro", false) ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO;
    }

    void cargar(MainActivity vista, InventarioViewModel vm) {
        store.data().firstOrError().subscribe(p -> vista.runOnUiThread(() -> {
            if (vista.isDestroyed()) return;
            boolean descendente = "NOMBRE_DESC".equals(p.get(ORDEN));
            if (vm.estado().descendente != descendente) {
                vm.estado().descendente = descendente;
                vm.emitir();
            }
        }), Preferencias::error);
    }

    void tema(boolean oscuro) {
        apariencia.edit().putBoolean("oscuro", oscuro).apply();
    }

    void orden(boolean desc) { guardar(ORDEN, desc ? "NOMBRE_DESC" : "NOMBRE_ASC"); }

    private void guardar(Preferences.Key<String> clave, String valor) {
        store.updateDataAsync(p -> {
            var copia = p.toMutablePreferences();
            copia.set(clave, valor);
            return Single.just(copia);
        }).subscribe(p -> {}, Preferencias::error);
    }

    private static void error(Throwable e) { Log.w("NJH", "No se pudo leer o guardar la preferencia", e); }
}

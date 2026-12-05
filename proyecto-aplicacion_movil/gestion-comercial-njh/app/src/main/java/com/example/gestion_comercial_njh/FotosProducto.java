package com.example.gestion_comercial_njh;

import android.graphics.Bitmap;
import android.util.LruCache;
import android.widget.ImageView;

import com.example.gestion_comercial_njh.data.InventarioRepository;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.example.gestion_comercial_njh.MainActivity.visible;
import static com.example.gestion_comercial_njh.data.Contrato.Producto;

final class FotosProducto {
    private final MainActivity vista;
    private final InventarioRepository repositorio;
    private final ExecutorService red = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> copias = new LruCache<>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String clave, Bitmap bitmap) { return bitmap.getByteCount(); }
    };

    FotosProducto(MainActivity vista) {
        this.vista = vista;
        repositorio = new InventarioRepository(vista.getApplicationContext());
    }

    void mostrar(ImageView imagen, Producto producto, boolean miniatura) {
        var e = vista.vm.estado();
        Long id = producto.idImagenPrincipal;
        if (!e.enLinea || !e.permite("IMAGEN.CONSULTAR") || id == null) {
            imagen.setTag(null);
            marcador(imagen, miniatura);
            return;
        }
        String uid = e.acceso.uid;
        String clave = uid + ":" + id + ":" + miniatura;
        if (clave.equals(imagen.getTag())) return;
        imagen.setTag(clave);
        marcador(imagen, miniatura);
        Bitmap cache = copias.get(clave);
        if (cache != null) { aplicar(imagen, cache); return; }
        int objetivo = miniatura ? Math.min(192, vista.getResources().getDimensionPixelSize(R.dimen.touch)) :
                Math.min(1440, vista.getResources().getDisplayMetrics().widthPixels);
        red.execute(() -> {
            try {
                Bitmap foto = repositorio.foto(uid, producto.idProducto, id, objetivo);
                if (foto == null) return;
                vista.runOnUiThread(() -> {
                    var actual = vista.vm.estado();
                    if (vista.isDestroyed() || !actual.enLinea || !actual.permite("IMAGEN.CONSULTAR") ||
                            !uid.equals(actual.acceso.uid)) return;
                    copias.put(clave, foto);
                    if (clave.equals(imagen.getTag())) aplicar(imagen, foto);
                });
            } catch (IOException | InventarioRepository.Fallo e1) {
                vista.runOnUiThread(() -> { if (clave.equals(imagen.getTag())) imagen.setTag(null); });
            } catch (InterruptedException e1) { Thread.currentThread().interrupt(); }
        });
    }

    private void marcador(ImageView imagen, boolean miniatura) {
        int relleno = miniatura ? vista.getResources().getDimensionPixelSize(R.dimen.gap) : 0;
        imagen.setPadding(relleno, relleno, relleno, relleno);
        imagen.setImageResource(miniatura ? R.drawable.njh_inventory_2 : 0);
        visible(imagen, miniatura);
    }

    private static void aplicar(ImageView imagen, Bitmap foto) {
        imagen.setPadding(0, 0, 0, 0);
        imagen.setImageBitmap(foto);
        visible(imagen, true);
    }

    void cerrar() { red.shutdownNow(); copias.evictAll(); }
}

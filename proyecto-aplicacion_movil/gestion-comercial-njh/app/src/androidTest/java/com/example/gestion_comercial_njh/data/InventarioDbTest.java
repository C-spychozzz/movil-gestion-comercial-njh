package com.example.gestion_comercial_njh.data;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.UUID;

import static com.example.gestion_comercial_njh.data.Contrato.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class InventarioDbTest {
    @Test public void salidaLocalNoReduceStockYSeAislaPorCuenta() {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String autor = UUID.randomUUID().toString();
        String otraCuenta = UUID.randomUUID().toString();
        try (var db = new InventarioDb(context, autor); var otra = new InventarioDb(context, otraCuenta)) {
            Producto producto = new Producto();
            producto.idProducto = 4;
            producto.nombre = "Cuaderno";
            producto.sku = "CUADERNO";
            producto.precioVenta = new BigDecimal("3.25");
            producto.activo = true;
            producto.stockConfirmado = 5;
            producto.revisionStock = 1L;
            producto.categoria = new Categoria("Papelería");
            producto.categoria.idCategoria = 1;
            Catalogo catalogo = new Catalogo();
            catalogo.obtenidoEnUtc = "2026-12-01T12:00:00Z";
            catalogo.productos = Collections.singletonList(producto);
            db.reemplazar(catalogo, "copia1");
            Movimiento salida = new Movimiento();
            salida.idOperacionMovil = UUID.randomUUID().toString();
            salida.idProducto = producto.idProducto;
            salida.codigoConcepto = Concepto.SALIDA_VENTA.name();
            salida.cantidad = 3;

            db.guardar(salida, true);
            assertEquals(Integer.valueOf(5), db.productos().get(0).stockConfirmado);
            assertEquals(salida.idOperacionMovil, db.intentos().get(0).movimiento.idOperacionMovil);
            assertTrue(otra.intentos().isEmpty());
            assertTrue(otra.productos().isEmpty());

            Confirmacion confirmacion = new Confirmacion();
            confirmacion.idMovimiento = 2;
            confirmacion.stockConfirmado = 2;
            confirmacion.revisionStock = 2L;
            confirmacion.confirmadoEnUtc = "2026-12-01T12:01:00Z";
            db.confirmado(db.intentos().get(0), confirmacion, true);
            db.reemplazar(catalogo, "copiaVieja");
            assertEquals(Integer.valueOf(2), db.productos().get(0).stockConfirmado);
            assertEquals(InventarioDb.CONFIRMADA, db.intentos().get(0).estado);
        } finally {
            for (String uid : new String[]{autor, otraCuenta})
                context.deleteDatabase("njh-" + UUID.nameUUIDFromBytes(uid.getBytes(StandardCharsets.UTF_8)) + ".db");
        }
    }
}

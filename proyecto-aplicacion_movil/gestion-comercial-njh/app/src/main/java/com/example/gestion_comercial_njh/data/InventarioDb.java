package com.example.gestion_comercial_njh.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.SystemClock;
import android.provider.Settings;

import com.google.gson.Gson;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.example.gestion_comercial_njh.data.Contrato.*;

final class InventarioDb extends SQLiteOpenHelper {
    static final String PENDIENTE = "PENDIENTE", INCIERTA = "CONFIRMACION_PENDIENTE",
            CONFIRMADA = "SINCRONIZADA", RECHAZADA = "RECHAZADA";
    private final Context context;
    private final Gson gson = new Gson();
    private final String uid;

    InventarioDb(Context context, String uid) {
        super(context, "njh-" + UUID.nameUUIDFromBytes(uid.getBytes(StandardCharsets.UTF_8)) + ".db", null, 2);
        this.context = context;
        this.uid = uid;
    }

    @Override public void onConfigure(SQLiteDatabase db) { db.setForeignKeyConstraintsEnabled(true); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE categoria_local (id INTEGER PRIMARY KEY, nombre TEXT NOT NULL)");
        db.execSQL("CREATE TABLE producto_local (id TEXT PRIMARY KEY, remoto INTEGER NOT NULL UNIQUE, " +
                "categoria INTEGER NOT NULL REFERENCES categoria_local(id), sku TEXT NOT NULL, nombre TEXT NOT NULL, " +
                "precio INTEGER NOT NULL CHECK(precio>=0), minimo INTEGER NOT NULL, stock INTEGER CHECK(stock>=0), " +
                "revision INTEGER, activo INTEGER NOT NULL CHECK(activo IN (0,1)), imagen_principal INTEGER)");
        db.execSQL("CREATE TABLE operacion_local (orden INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT NOT NULL UNIQUE, " +
                "autor TEXT NOT NULL, producto TEXT NOT NULL REFERENCES producto_local(id), " +
                "automatico INTEGER NOT NULL CHECK(automatico IN (0,1)), estado TEXT NOT NULL " +
                "CHECK(estado IN ('PENDIENTE','CONFIRMACION_PENDIENTE','SINCRONIZADA','RECHAZADA')), problema TEXT, creada TEXT NOT NULL)");
        db.execSQL("CREATE INDEX cola ON operacion_local(estado,automatico,orden)");
        db.execSQL("CREATE TABLE movimiento_local (uuid TEXT PRIMARY KEY REFERENCES operacion_local(uuid), " +
                "concepto TEXT NOT NULL, cantidad INTEGER NOT NULL CHECK(cantidad>0), motivo TEXT, revision INTEGER, " +
                "referencia INTEGER, kardex INTEGER, confirmado TEXT)");
        db.execSQL("CREATE TABLE snapshot_local (recurso TEXT PRIMARY KEY, contenido TEXT, obtenido TEXT, comprobado TEXT, etag TEXT)");
        db.execSQL("CREATE TABLE acceso_local (uid TEXT PRIMARY KEY, validado TEXT NOT NULL, hasta TEXT NOT NULL, " +
                "inicio INTEGER NOT NULL, arranque INTEGER NOT NULL, propietario INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE permiso_local (uid TEXT REFERENCES acceso_local(uid) ON DELETE CASCADE, " +
                "permiso TEXT NOT NULL, PRIMARY KEY(uid,permiso))");
        db.execSQL("CREATE TABLE opcion_menu_local (uid TEXT REFERENCES acceso_local(uid) ON DELETE CASCADE, " +
                "codigo TEXT NOT NULL, orden INTEGER NOT NULL, conexion INTEGER NOT NULL, PRIMARY KEY(uid,codigo))");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion == 1 && newVersion == 2) {
            db.execSQL("ALTER TABLE producto_local ADD COLUMN imagen_principal INTEGER");
            db.execSQL("UPDATE snapshot_local SET etag=NULL WHERE recurso='catalogo'");
            return;
        }
        throw new SQLiteException("Migración SQLite no disponible.");
    }

    void guardarAcceso(Acceso acceso, long inicio) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Acceso anterior = accesoLocal();
            db.delete("acceso_local", null, null);
            if (!acceso.permite(STOCK)) db.execSQL("UPDATE producto_local SET stock=NULL, revision=NULL, minimo=0");
            if (!acceso.permite("IMAGEN.CONSULTAR")) db.execSQL("UPDATE producto_local SET imagen_principal=NULL");
            if (!acceso.permite(NEGOCIO)) db.delete("snapshot_local", "recurso='negocio'", null);
            if (anterior == null || !anterior.permisos.equals(acceso.permisos))
                db.execSQL("UPDATE snapshot_local SET etag=NULL WHERE recurso='catalogo'");
            if (acceso.activo() && acceso.validadoEnUtc != null && acceso.accesoLocalHastaUtc != null) {
                db.execSQL("INSERT INTO acceso_local VALUES (?,?,?,?,?,?)", new Object[]{
                        uid, acceso.validadoEnUtc, acceso.accesoLocalHastaUtc, inicio, arranque(), acceso.esPropietarioInicial ? 1 : 0});
                for (String permiso : acceso.permisos)
                    db.execSQL("INSERT INTO permiso_local VALUES (?,?)", new Object[]{uid, permiso});
                for (Opcion opcion : acceso.opcionesMenu)
                    db.execSQL("INSERT INTO opcion_menu_local VALUES (?,?,?,?)",
                            new Object[]{uid, opcion.codigo, opcion.orden, opcion.requiereConexion ? 1 : 0});
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void invalidar() { getWritableDatabase().delete("acceso_local", null, null); }

    Acceso accesoLocal() {
        SQLiteDatabase db = getReadableDatabase();
        Acceso acceso = new Acceso();
        try (Cursor c = db.rawQuery("SELECT validado,hasta,inicio,arranque,propietario FROM acceso_local WHERE uid=?", new String[]{uid})) {
            if (!c.moveToFirst()) return null;
            long transcurrido = SystemClock.elapsedRealtime() - c.getLong(2);
            long plazo = Duration.between(Instant.parse(c.getString(0)), Instant.parse(c.getString(1))).toMillis();
            if (c.getInt(3) < 0 || c.getInt(3) != arranque() || transcurrido < 0 || transcurrido >= plazo)
                return null;
            acceso.esPropietarioInicial = c.getInt(4) != 0;
        }
        acceso.uid = uid;
        acceso.estado = "ACTIVO";
        acceso.configuracionInicialCompleta = true;
        acceso.permisos = new ArrayList<>();
        acceso.opcionesMenu = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT permiso FROM permiso_local WHERE uid=? ORDER BY permiso", new String[]{uid})) {
            while (c.moveToNext()) acceso.permisos.add(c.getString(0));
        }
        try (Cursor c = db.rawQuery("SELECT codigo,orden,conexion FROM opcion_menu_local WHERE uid=? ORDER BY orden", new String[]{uid})) {
            while (c.moveToNext()) {
                Opcion opcion = new Opcion();
                opcion.codigo = c.getString(0);
                opcion.orden = c.getInt(1);
                opcion.requiereConexion = c.getInt(2) != 0;
                acceso.opcionesMenu.add(opcion);
            }
        }
        return acceso;
    }

    private int arranque() { return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1); }

    void reemplazar(Catalogo catalogo, String etag) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("UPDATE producto_local SET activo=0");
            for (Producto p : catalogo.productos) {
                db.execSQL("INSERT OR IGNORE INTO categoria_local VALUES (?,?)",
                        new Object[]{p.categoria.idCategoria, p.categoria.nombre});
                db.execSQL("UPDATE categoria_local SET nombre=? WHERE id=?", new Object[]{p.categoria.nombre, p.categoria.idCategoria});
                long precio = p.precioVenta.movePointRight(2).longValueExact();
                db.execSQL("INSERT OR IGNORE INTO producto_local VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                        new Object[]{UUID.randomUUID().toString(), p.idProducto, p.categoria.idCategoria, p.sku, p.nombre,
                                precio, p.stockMinimo, p.stockConfirmado, p.revisionStock, p.activo ? 1 : 0, p.idImagenPrincipal});
                db.execSQL("UPDATE producto_local SET categoria=?, sku=?, nombre=?, precio=?, minimo=?, activo=?, imagen_principal=? WHERE remoto=?",
                        new Object[]{p.categoria.idCategoria, p.sku, p.nombre, precio, p.stockMinimo,
                                p.activo ? 1 : 0, p.idImagenPrincipal, p.idProducto});
                db.execSQL("UPDATE producto_local SET stock=?, revision=? WHERE remoto=? AND (? IS NULL OR revision IS NULL OR revision<=?)",
                        new Object[]{p.stockConfirmado, p.revisionStock, p.idProducto, p.revisionStock, p.revisionStock});
            }
            db.execSQL("INSERT OR REPLACE INTO snapshot_local VALUES ('catalogo',NULL,?,?,?)",
                    new Object[]{catalogo.obtenidoEnUtc, Instant.now().toString(), etag});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    List<Producto> productos() {
        List<Producto> productos = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT p.remoto,p.sku,p.nombre,p.precio,p.minimo,p.stock,p.revision,c.id,c.nombre,p.imagen_principal " +
                "FROM producto_local p JOIN categoria_local c ON c.id=p.categoria WHERE p.activo=1", null)) {
            while (c.moveToNext()) {
                Producto p = new Producto();
                p.idProducto = c.getLong(0);
                p.sku = c.getString(1);
                p.nombre = c.getString(2);
                p.precioVenta = BigDecimal.valueOf(c.getLong(3), 2);
                p.stockMinimo = c.getInt(4);
                p.stockConfirmado = c.isNull(5) ? null : c.getInt(5);
                p.revisionStock = c.isNull(6) ? null : c.getLong(6);
                p.activo = true;
                p.categoria = new Categoria(c.getString(8));
                p.categoria.idCategoria = c.getInt(7);
                p.idImagenPrincipal = c.isNull(9) ? null : c.getLong(9);
                productos.add(p);
            }
        }
        return productos;
    }

    String obtenido() { return snapshot("catalogo", "obtenido"); }
    String etag() { return snapshot("catalogo", "etag"); }
    void posponerEnvios(long ms) {
        long ahora = SystemClock.elapsedRealtime();
        long hasta = ahora + Math.min(ms, Long.MAX_VALUE - ahora);
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO snapshot_local VALUES ('pausa_envios',?,?,NULL,NULL)",
                new Object[]{Integer.toString(arranque()), Long.toString(hasta)});
    }
    boolean envioPospuesto() {
        int actual = arranque();
        String inicio = snapshot("pausa_envios", "contenido");
        String hasta = snapshot("pausa_envios", "obtenido");
        return actual >= 0 && Integer.toString(actual).equals(inicio) && hasta != null &&
                SystemClock.elapsedRealtime() < Long.parseLong(hasta);
    }
    void comprobado() {
        getWritableDatabase().execSQL("UPDATE snapshot_local SET comprobado=? WHERE recurso='catalogo'",
                new Object[]{Instant.now().toString()});
    }
    void negocio(Negocio negocio) {
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO snapshot_local VALUES ('negocio',?,?,?,NULL)",
                new Object[]{gson.toJson(negocio), Instant.now().toString(), Instant.now().toString()});
    }
    Negocio negocio() { return gson.fromJson(snapshot("negocio", "contenido"), Negocio.class); }
    private String snapshot(String recurso, String campo) {
        try (Cursor c = getReadableDatabase().query("snapshot_local", new String[]{campo}, "recurso=?",
                new String[]{recurso}, null, null, null)) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    void guardar(Movimiento movimiento, boolean automatico) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("INSERT INTO operacion_local(uuid,autor,producto,automatico,estado,creada) VALUES (?,?, " +
                            "(SELECT id FROM producto_local WHERE remoto=? AND activo=1),?,?,?)",
                    new Object[]{movimiento.idOperacionMovil, uid, movimiento.idProducto, automatico ? 1 : 0, PENDIENTE, Instant.now().toString()});
            db.execSQL("INSERT INTO movimiento_local VALUES (?,?,?,?,?,?,NULL,NULL)",
                    new Object[]{movimiento.idOperacionMovil, movimiento.codigoConcepto, movimiento.cantidad,
                            movimiento.motivo, movimiento.revisionStockEsperada, movimiento.idMovimientoReferencia});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    List<Intento> intentos() {
        List<Intento> intentos = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT o.uuid,o.automatico,o.estado,o.problema,p.remoto," +
                "m.concepto,m.cantidad,m.motivo,m.revision,m.referencia,m.kardex FROM operacion_local o " +
                "JOIN movimiento_local m ON m.uuid=o.uuid JOIN producto_local p ON p.id=o.producto WHERE o.autor=? ORDER BY o.orden",
                new String[]{uid})) {
            while (c.moveToNext()) {
                Intento i = new Intento();
                i.movimiento = new Movimiento();
                i.movimiento.idOperacionMovil = c.getString(0);
                i.automatico = c.getInt(1) != 0;
                i.estado = c.getString(2);
                i.problema = c.getString(3);
                i.movimiento.idProducto = c.getLong(4);
                i.movimiento.codigoConcepto = c.getString(5);
                i.movimiento.cantidad = c.getInt(6);
                i.movimiento.motivo = c.getString(7);
                i.movimiento.revisionStockEsperada = c.isNull(8) ? null : c.getLong(8);
                i.movimiento.idMovimientoReferencia = c.isNull(9) ? null : c.getLong(9);
                i.idMovimiento = c.getLong(10);
                intentos.add(i);
            }
        }
        return intentos;
    }

    void estado(Intento i, String estado, String problema) {
        ContentValues cambios = new ContentValues();
        cambios.put("estado", estado);
        cambios.put("problema", problema);
        getWritableDatabase().update("operacion_local", cambios, "uuid=? AND autor=?",
                new String[]{i.movimiento.idOperacionMovil, uid});
    }

    void confirmado(Intento i, Confirmacion confirmacion, boolean permiteStock) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("UPDATE movimiento_local SET kardex=?, confirmado=? WHERE uuid=?",
                    new Object[]{confirmacion.idMovimiento, confirmacion.confirmadoEnUtc, i.movimiento.idOperacionMovil});
            estado(i, CONFIRMADA, null);
            if (permiteStock && confirmacion.revisionStock != null && confirmacion.stockConfirmado != null) {
                db.execSQL("UPDATE producto_local SET stock=?, revision=? WHERE remoto=? AND (revision IS NULL OR revision<=?)",
                        new Object[]{confirmacion.stockConfirmado, confirmacion.revisionStock, i.movimiento.idProducto, confirmacion.revisionStock});
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
}

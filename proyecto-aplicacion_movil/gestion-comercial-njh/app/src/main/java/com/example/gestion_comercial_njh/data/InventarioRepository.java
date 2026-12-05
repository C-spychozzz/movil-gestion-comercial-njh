package com.example.gestion_comercial_njh.data;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.SystemClock;

import com.example.gestion_comercial_njh.BuildConfig;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.JsonObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import okhttp3.OkHttpClient;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

import static com.example.gestion_comercial_njh.data.Contrato.*;
import static com.example.gestion_comercial_njh.data.InventarioDb.*;

public final class InventarioRepository {
    private static final Object SERIAL = new Object();
    private final Context context;
    private final Api api;
    private static final MediaType TEXTO = MediaType.get("text/plain");
    private static final MediaType BINARIO = MediaType.get("application/octet-stream");
    private static final int LIMITE_IMAGEN = 5 * 1024 * 1024;
    private static final OkHttpClient TRANSPORTE = new OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false).followRedirects(false).build();
    private final FirebaseAuth auth;
    private final Gson gson = new Gson();

    public InventarioRepository(Context context) {
        this.context = context.getApplicationContext();
        auth = BuildConfig.AUTENTICACION_LOCAL || FirebaseApp.getApps(context).isEmpty() ? null : FirebaseAuth.getInstance();
        api = BuildConfig.API_URL.isEmpty() ? null : new Retrofit.Builder().baseUrl(BuildConfig.API_URL)
                .client(TRANSPORTE)
                .addConverterFactory(GsonConverterFactory.create()).build().create(Api.class);
    }

    public boolean authDisponible() { return BuildConfig.AUTENTICACION_LOCAL ? api != null : auth != null; }
    private FirebaseUser usuario() { return auth == null ? null : auth.getCurrentUser(); }
    public String uid() {
        if (BuildConfig.AUTENTICACION_LOCAL) return sesionLocal().getString("uid", null);
        FirebaseUser user = usuario();
        return user == null ? null : user.getUid();
    }

    private android.content.SharedPreferences sesionLocal() {
        return context.getSharedPreferences("njh_sesion_local", Context.MODE_PRIVATE);
    }

    public void autenticarLocal(String correo, String clave, Vinculo nombre, boolean trabajador) throws IOException, Fallo {
        comprobarApi();
        synchronized (SERIAL) {
            var entrada = new com.google.gson.JsonObject();
            entrada.addProperty("correo", correo);
            entrada.addProperty("clave", clave);
            if (nombre != null) {
                entrada.addProperty("nombres", nombre.nombres);
                entrada.addProperty("apellidos", nombre.apellidos);
                entrada.addProperty("trabajador", trabajador);
            }
            var autorizacion = cuerpo((nombre == null ? api.sesionLocal(entrada) : api.registroLocal(entrada)).execute());
            var token = autorizacion.get("accessToken");
            if (token == null || !token.isJsonPrimitive()) throw new Fallo(401, "SESION_NO_VALIDA", null);
            String cabecera = "Bearer " + token.getAsString();
            var cuenta = cuerpo(api.acceso(cabecera).execute());
            if (!sesionLocal().edit().putString("uid", cuenta.uid).putString("token", cabecera).commit())
                throw new Fallo(0, "ERROR_LOCAL", null);
        }
    }

    public String estadoInicial() throws IOException, Fallo {
        comprobarApi();
        return cuerpo(api.estado().execute()).estado;
    }

    public String reiniciarPruebas() throws IOException, Fallo, InterruptedException {
        if (!BuildConfig.DEBUG || BuildConfig.AUTENTICACION_LOCAL) throw new Fallo(403, "REINICIO_NO_DISPONIBLE", null);
        comprobarApi();
        var cuenta = usuario();
        if (cuenta == null) throw new Fallo(401, "SESION_NO_VALIDA", null);
        var resultado = cuerpo(api.reiniciarPruebas(token(cuenta, true)).execute());
        cerrarSesion();
        return resultado.estado == null ? estadoInicial() : resultado.estado;
    }

    public void autenticar(String correo, String clave, boolean crear) throws Fallo, InterruptedException {
        if (auth == null) throw new Fallo(0, "FIREBASE_SIN_CONFIGURAR", null);
        synchronized (SERIAL) {
            var resultado = esperar(crear ? auth.createUserWithEmailAndPassword(correo, clave) :
                    auth.signInWithEmailAndPassword(correo, clave));
            if (crear && resultado.getUser() != null) esperar(resultado.getUser().sendEmailVerification());
        }
    }

    public void reenviarVerificacion() throws Fallo, InterruptedException {
        var user = usuario();
        if (user == null) throw new Fallo(401, "SESION_NO_VALIDA", null);
        esperar(user.sendEmailVerification());
    }

    public void enviarRecuperacion(String correo) throws Fallo, InterruptedException {
        if (auth == null) throw new Fallo(0, "FIREBASE_SIN_CONFIGURAR", null);
        try {
            esperar(auth.sendPasswordResetEmail(correo));
        } catch (Fallo e) {
            if (!"ERROR_USER_NOT_FOUND".equals(e.codigo)) throw e;
        }
    }

    public boolean correoVerificado() throws Fallo, InterruptedException {
        var user = usuario();
        if (user == null) throw new Fallo(401, "SESION_NO_VALIDA", null);
        esperar(user.reload());
        comprobarCuenta(user.getUid());
        return usuario().isEmailVerified();
    }

    public void vincular(Vinculo datos, boolean trabajador) throws IOException, Fallo, InterruptedException {
        comprobarApi();
        var user = usuario();
        if (user == null) throw new Fallo(401, "SESION_NO_VALIDA", null);
        esperar(user.reload());
        String token = token(user, true);
        cuerpo((trabajador ? api.registrarTrabajador(token, datos) : api.vincular(token, datos)).execute());
        comprobarCuenta(user.getUid());
    }

    public Acceso validar() throws IOException, Fallo, InterruptedException {
        synchronized (SERIAL) {
            String uid = uid();
            if (uid == null) throw new Fallo(401, "SESION_NO_VALIDA", null);
            try (InventarioDb db = new InventarioDb(context, uid)) {
                return validar(uid, db);
            }
        }
    }

    private Acceso validar(String uid, InventarioDb db) throws IOException, Fallo, InterruptedException {
        long inicio = SystemClock.elapsedRealtime();
        try {
            Acceso acceso = cuerpo(pedir(uid, t -> api.acceso(t)));
            if (!uid.equals(acceso.uid)) throw new Fallo(403, "CUENTA_SIN_VINCULAR", null);
            db.guardarAcceso(acceso, inicio);
            return acceso;
        } catch (Fallo e) {
            if (e.bloqueaCuenta()) db.invalidar();
            throw e;
        }
    }

    public List<Rol> roles() throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.roles(t)));
    }

    public RolesEditables rolesEditables() throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.rolesEditables(t)));
    }

    public void editarRol(Rol seleccion) throws IOException, Fallo, InterruptedException {
        cuerpo(pedir(uid(), t -> api.editarRol(t, seleccion.codigo, seleccion)));
    }

    public List<MetodoPago> metodosPago() throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.metodosPago(t)));
    }

    public String reportePdf(SolicitudReportePdf solicitud) throws IOException, Fallo, InterruptedException {
        String uid = uid();
        var reporte = cuerpo(pedir(uid, t -> api.generarPdf(t, solicitud)));
        return cuerpo(pedir(uid, t -> api.urlReportePdf(t, reporte.idReportePdf))).url;
    }

    public BoletaBeta prepararBoleta(int venta) throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.prepararBoleta(t, venta)));
    }

    public String enlaceBoleta(int venta, long boleta) throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.urlBoleta(t, venta, boleta))).url;
    }

    public BoletaBeta procesarBoleta(int venta, long boleta) throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.procesarBoleta(t, venta, boleta)));
    }

    private android.content.SharedPreferences ventasLocales() {
        return context.getSharedPreferences("njh_ventas", Context.MODE_PRIVATE);
    }

    public NuevaVenta ventaPendiente() {
        String uid = uid();
        return uid == null ? null : gson.fromJson(ventasLocales().getString(uid, null), NuevaVenta.class);
    }

    public Venta registrarVenta(NuevaVenta nueva) throws IOException, Fallo, InterruptedException {
        String uid = uid();
        if (uid == null) throw new Fallo(401, "SESION_NO_VALIDA", null);
        var archivo = ventasLocales();
        var previo = gson.fromJson(archivo.getString(uid, null), NuevaVenta.class);
        if (previo != null && !previo.claveIdempotencia.equals(nueva.claveIdempotencia))
            throw new Fallo(409, "VENTA_PENDIENTE", null);
        var datos = previo == null ? nueva : previo;
        if (previo == null && !archivo.edit().putString(uid, gson.toJson(datos)).commit())
            throw new Fallo(0, "ERROR_LOCAL", null);
        try {
            Venta venta = cuerpo(pedir(uid, t -> api.registrarVenta(t, datos)));
            if (!archivo.edit().remove(uid).putString("confirmada:" + uid, gson.toJson(venta)).commit())
                throw new Fallo(0, "ERROR_LOCAL", null);
            return venta;
        } catch (Fallo fallo) {
            if (fallo.estado == 400 || fallo.estado == 404 || fallo.estado == 409 && !"UUID_REUTILIZADO".equals(fallo.codigo))
                archivo.edit().remove(uid).commit();
            throw fallo;
        }
    }

    public Venta ventaConfirmada() {
        String uid = uid();
        return uid == null ? null : gson.fromJson(ventasLocales().getString("confirmada:" + uid, null), Venta.class);
    }

    public Venta consultarVenta(int id) throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.consultarVenta(t, id)));
    }

    public void reconocerVenta() throws Fallo {
        String uid = uid();
        if (uid != null && !ventasLocales().edit().remove("confirmada:" + uid).commit())
            throw new Fallo(0, "ERROR_LOCAL", null);
    }

    public Acceso configurar(Configuracion entrada) throws IOException, Fallo, InterruptedException {
        String uid = uid();
        try {
            cuerpo(pedir(uid, t -> api.configurar(t, entrada)));
        } catch (IOException | Fallo fallo) {
            if (fallo instanceof Fallo && ((Fallo) fallo).estado != 429 && ((Fallo) fallo).estado < 500 &&
                    !"CONFIGURACION_YA_COMPLETADA".equals(((Fallo) fallo).codigo)) throw fallo;
            Acceso acceso = validar();
            if (!acceso.activo()) throw fallo;
            return acceso;
        }
        return validar();
    }

    public List<Categoria> categorias() throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.categorias(t)));
    }
    public GestionCatalogo gestionCatalogo() throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.gestionCatalogo(t)));
    }

    public Detalle detalle(long id) throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.detalle(t, id)));
    }

    public void editarProducto(long id, AltaProducto datos) throws IOException, Fallo, InterruptedException {
        cuerpo(pedir(uid(), t -> api.editarProducto(t, id, datos)));
    }

    public void estadoProducto(long id, boolean activo) throws IOException, Fallo, InterruptedException {
        cuerpo(pedir(uid(), t -> api.estadoProducto(t, id, bandera("activo", activo))));
    }

    public void estadoCategoria(int id, boolean activo) throws IOException, Fallo, InterruptedException {
        cuerpo(pedir(uid(), t -> api.estadoCategoria(t, id, bandera("activo", activo))));
    }

    public void editarCategoria(int id, String nombre) throws IOException, Fallo, InterruptedException {
        cuerpo(pedir(uid(), t -> api.editarCategoria(t, id, new Categoria(nombre))));
    }

    public void guardarAtributo(Integer id, Atributo datos) throws IOException, Fallo, InterruptedException {
        cuerpo(pedir(uid(), t -> id == null ? api.crearAtributo(t, datos) : api.editarAtributo(t, id, datos)));
    }

    public void vinculo(int categoria, int atributo, Boolean obligatorio) throws IOException, Fallo, InterruptedException {
        cuerpo(pedir(uid(), t -> obligatorio == null ? api.retirarAtributo(t, categoria, atributo) :
                api.asignarAtributo(t, categoria, atributo, bandera("obligatorio", obligatorio))));
    }

    public List<Imagen> imagenes(long producto) throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.imagenes(t, producto)));
    }

    public Bitmap foto(String uid, long producto, long imagen, int objetivo) throws IOException, Fallo, InterruptedException {
        Imagen firmada = cuerpo(pedir(uid, t -> api.imagenFirmada(t, producto, imagen)));
        Bitmap foto = descargarImagen(firmada.url, objetivo);
        comprobarCuenta(uid);
        return foto;
    }

    public void cargarImagen(long producto, String uuid, byte[] datos) throws IOException, Fallo, InterruptedException {
        var archivo = MultipartBody.Part.createFormData("archivo", "producto", RequestBody.create(datos, BINARIO));
        cuerpo(pedir(uid(), t -> api.cargarImagen(t, producto, RequestBody.create(uuid, TEXTO), archivo)));
    }

    public void retirarImagen(long producto, long imagen) throws IOException, Fallo, InterruptedException {
        cuerpo(pedir(uid(), t -> api.retirarImagen(t, producto, imagen)));
    }

    public byte[] leerImagen(Uri uri) throws IOException, Fallo {
        try (InputStream entrada = context.getContentResolver().openInputStream(uri)) { return leerImagen(entrada); }
    }

    public Bitmap descargarImagen(String url, int objetivo) throws IOException, Fallo {
        HttpUrl direccion = HttpUrl.parse(url);
        if (!archivoAutorizado(direccion))
            throw new Fallo(400, "IMAGEN_INVALIDA", null);
        try (var respuesta = TRANSPORTE.newCall(new Request.Builder().url(direccion).build()).execute()) {
            if (!respuesta.isSuccessful() || respuesta.body() == null) throw new IOException("Imagen no disponible");
            return decodificarImagen(leerImagen(respuesta.body().byteStream()), objetivo);
        }
    }

    public static Bitmap decodificarImagen(byte[] datos, int objetivo) throws Fallo {
        var opciones = new BitmapFactory.Options();
        opciones.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(datos, 0, datos.length, opciones);
        String tipo = opciones.outMimeType;
        if (opciones.outWidth <= 0 || opciones.outHeight <= 0 ||
                !("image/png".equals(tipo) || "image/jpeg".equals(tipo) || "image/webp".equals(tipo)))
            throw new Fallo(400, "IMAGEN_INVALIDA", null);
        opciones.inJustDecodeBounds = false;
        opciones.inSampleSize = 1;
        while (Math.max(opciones.outWidth, opciones.outHeight) / opciones.inSampleSize > objetivo * 2)
            opciones.inSampleSize *= 2;
        Bitmap imagen = BitmapFactory.decodeByteArray(datos, 0, datos.length, opciones);
        if (imagen == null) throw new Fallo(400, "IMAGEN_INVALIDA", null);
        return imagen;
    }

    public static boolean archivoAutorizado(HttpUrl direccion) {
        if (direccion == null || !direccion.username().isEmpty() || !direccion.password().isEmpty()) return false;
        if (!BuildConfig.MODO_LOCAL) return direccion.isHttps();
        var api = HttpUrl.get(BuildConfig.API_URL);
        return direccion.scheme().equals(api.scheme()) && direccion.host().equals(api.host()) &&
                direccion.port() == api.port() && direccion.encodedPath().equals("/api/v1/local/archivo");
    }

    private static byte[] leerImagen(InputStream entrada) throws IOException, Fallo {
        if (entrada == null) throw new Fallo(400, "IMAGEN_INVALIDA", null);
        var buffer = new ByteArrayOutputStream();
        byte[] bloque = new byte[16 * 1024];
        int leido;
        while ((leido = entrada.read(bloque)) != -1) {
            if (buffer.size() + leido > LIMITE_IMAGEN) throw new Fallo(400, "IMAGEN_INVALIDA", null);
            buffer.write(bloque, 0, leido);
        }
        if (buffer.size() == 0) throw new Fallo(400, "IMAGEN_INVALIDA", null);
        return buffer.toByteArray();
    }

    private static JsonObject bandera(String clave, boolean valor) {
        var json = new JsonObject();
        json.addProperty(clave, valor);
        return json;
    }

    public Dashboard dashboard() throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.dashboard(t)));
    }

    public EstadoStock reporteStock(Long producto, Long cursor) throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.reporteStock(t, producto, cursor)));
    }

    public Historial reporteMovimientos(Long producto, String desde, String hasta, Long cursor)
            throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.reporteMovimientos(t, producto, desde, hasta, cursor)));
    }

    public Eventos eventos(Long cursor) throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.eventos(t, cursor)));
    }

    public Evento evento(long id) throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.evento(t, id)));
    }

    public Copia editarNegocio(Negocio negocio) throws IOException, Fallo, InterruptedException {
        synchronized (SERIAL) {
            String uid = uid();
            Negocio actualizado = cuerpo(pedir(uid, t -> api.editarNegocio(t, negocio)));
            try (var db = new InventarioDb(context, uid)) { db.negocio(actualizado); }
            return copia(null);
        }
    }

    public Historial historial(long producto, Long antesDe) throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.historial(t, producto, antesDe)));
    }

    public List<Trabajador> trabajadores() throws IOException, Fallo, InterruptedException {
        return cuerpo(pedir(uid(), t -> api.trabajadores(t)));
    }

    public void gestionar(int id, CambioTrabajador cambio) throws IOException, Fallo, InterruptedException {
        cuerpo(pedir(uid(), t -> api.gestionar(t, id, cambio)));
    }

    public void crearCategoria(String nombre) throws IOException, Fallo, InterruptedException {
        cuerpo(pedir(uid(), t -> api.crearCategoria(t, new Categoria(nombre))));
    }

    public void crearProducto(AltaProducto producto) throws IOException, Fallo, InterruptedException {
        cuerpo(pedir(uid(), t -> api.crearProducto(t, producto)));
    }

    public void cerrarSesion() {
        synchronized (SERIAL) {
            String uid = uid();
            if (uid == null) return;
            try (InventarioDb db = new InventarioDb(context, uid)) {
                try { db.invalidar(); }
                finally {
                    if (BuildConfig.AUTENTICACION_LOCAL) sesionLocal().edit().clear().commit();
                    else auth.signOut();
                }
            }
        }
    }

    public Copia copia(Acceso validado) {
        synchronized (SERIAL) {
            String uid = uid();
            if (uid == null) return new Copia(null, Collections.emptyList(), Collections.emptyList(), null, null);
            try (InventarioDb db = new InventarioDb(context, uid)) {
                Acceso acceso = validado != null && uid.equals(validado.uid) ? validado : db.accesoLocal();
                return new Copia(acceso, acceso != null && acceso.permite(CATALOGO) ? db.productos() : Collections.emptyList(),
                        acceso != null ? db.intentos() : Collections.emptyList(),
                        acceso != null && acceso.permite(CATALOGO) ? db.obtenido() : null,
                        acceso != null && acceso.permite(NEGOCIO) ? db.negocio() : null);
            }
        }
    }

    public void guardar(Movimiento movimiento) throws Fallo {
        synchronized (SERIAL) {
            String uid = uid();
            if (uid == null) throw new Fallo(401, "SESION_NO_VALIDA", null);
            try (InventarioDb db = new InventarioDb(context, uid)) {
                Acceso acceso = db.accesoLocal();
                Concepto concepto = Concepto.valueOf(movimiento.codigoConcepto);
                if (acceso == null || !acceso.permite(concepto.permiso) || !acceso.permite(STOCK))
                    throw new Fallo(403, "PERMISO_INSUFICIENTE", null);
                if (movimiento.idMovimientoReferencia != null && !permiteCompensar(acceso))
                    throw new Fallo(403, "PERMISO_INSUFICIENTE", null);
                db.guardar(movimiento, concepto.automatico && movimiento.idMovimientoReferencia == null);
            }
        }
    }

    public boolean sincronizar(String uid, String manual) throws IOException, Fallo, InterruptedException {
        synchronized (SERIAL) {
            comprobarCuenta(uid);
            try (InventarioDb db = new InventarioDb(context, uid)) {
                Acceso acceso = validar(uid, db);
                if (!acceso.activo()) return false;
                boolean reintentar = db.envioPospuesto();
                for (Intento i : reintentar ? Collections.<Intento>emptyList() : db.intentos()) {
                    comprobarCuenta(uid);
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    if (manual == null ? !i.automatico : !manual.equals(i.movimiento.idOperacionMovil)) continue;
                    if (!PENDIENTE.equals(i.estado) && !INCIERTA.equals(i.estado)) continue;
                    if (enviar(uid, db, i, acceso)) {
                        reintentar = true;
                        break;
                    }
                }
                try {
                    if (acceso.permite(CATALOGO)) {
                        Response<Catalogo> respuesta = pedir(uid, t -> api.catalogo(t, db.etag()));
                        if (respuesta.code() == 304) {
                            cerrarError(respuesta.errorBody());
                            db.comprobado();
                        } else db.reemplazar(cuerpo(respuesta), respuesta.headers().get("ETag"));
                    }
                    if (acceso.permite(NEGOCIO)) db.negocio(cuerpo(pedir(uid, t -> api.negocio(t))));
                } catch (Fallo e) {
                    if (e.bloqueaCuenta()) db.invalidar();
                    throw e;
                }
                return reintentar;
            }
        }
    }

    private boolean enviar(String uid, InventarioDb db, Intento i, Acceso acceso) throws Fallo, InterruptedException {
        boolean incierto = INCIERTA.equals(i.estado);
        if (!acceso.permite(Concepto.valueOf(i.movimiento.codigoConcepto).permiso) || !acceso.permite(STOCK) ||
                i.movimiento.idMovimientoReferencia != null && !permiteCompensar(acceso)) {
            if (incierto && acceso.permite(PROPIO)) consultar(uid, db, i);
            return false;
        }
        db.estado(i, INCIERTA, null);
        try {
            Confirmacion confirmacion = cuerpo(pedir(uid, t -> api.registrar(t, i.movimiento)));
            db.confirmado(i, confirmacion, acceso.permite(STOCK));
        } catch (java.net.UnknownHostException | java.net.ConnectException | java.net.NoRouteToHostException e) {
            if (!incierto) db.estado(i, PENDIENTE, null);
            return true;
        } catch (IOException e) {
            return true;
        } catch (Fallo e) {
            if (e.bloqueaCuenta()) {
                if (!incierto) db.estado(i, PENDIENTE, null);
                db.invalidar();
                throw e;
            }
            if (e.estado == 403 && incierto) {
                if (acceso.permite(PROPIO)) consultar(uid, db, i);
            } else if (e.estado == 400 || e.estado == 403 || e.estado == 409 ||
                    e.estado == 404 && "PRODUCTO_NO_ENCONTRADO".equals(e.codigo)) {
                db.estado(i, RECHAZADA, e.titulo);
            } else {
                if (e.esperaMs > 0) db.posponerEnvios(e.esperaMs);
                return true;
            }
        }
        return false;
    }

    private void consultar(String uid, InventarioDb db, Intento i) throws Fallo, InterruptedException {
        try {
            db.confirmado(i, cuerpo(pedir(uid, t -> api.confirmar(t, i.movimiento.idOperacionMovil))), false);
        } catch (IOException e) {
            // La siguiente validación puede volver a consultar este UUID.
        } catch (Fallo e) {
            if (e.bloqueaCuenta()) {
                db.invalidar();
                throw e;
            }
        }
    }

    private interface Solicitud<T> { Call<T> conToken(String token); }
    private <T> Response<T> pedir(String uid, Solicitud<T> solicitud) throws IOException, Fallo, InterruptedException {
        comprobarApi();
        if (BuildConfig.AUTENTICACION_LOCAL) {
            comprobarCuenta(uid);
            String cabecera = sesionLocal().getString("token", null);
            if (cabecera == null) throw new Fallo(401, "SESION_NO_VALIDA", null);
            Response<T> respuesta = solicitud.conToken(cabecera).execute();
            comprobarCuenta(uid);
            if (respuesta.code() == 401) cerrarSesion();
            return respuesta;
        }
        FirebaseUser user = usuario();
        if (user == null || uid == null || !uid.equals(user.getUid())) throw new Fallo(401, "SESION_NO_VALIDA", null);
        Response<T> respuesta = solicitud.conToken(token(user, false)).execute();
        if (respuesta.code() == 401) {
            cerrarError(respuesta.errorBody());
            comprobarCuenta(uid);
            respuesta = solicitud.conToken(token(user, true)).execute();
        }
        comprobarCuenta(uid);
        return respuesta;
    }

    private void comprobarCuenta(String esperada) throws Fallo {
        if (esperada == null || !esperada.equals(uid())) throw new Fallo(401, "SESION_NO_VALIDA", null);
    }

    private void comprobarApi() throws Fallo {
        if (api == null) throw new Fallo(0, "API_SIN_CONFIGURAR", null);
    }

    private String token(FirebaseUser user, boolean renovar) throws InterruptedException, Fallo {
        String token;
        try {
            token = esperar(user.getIdToken(renovar)).getToken();
        } catch (Fallo e) {
            if ("SIN_CONEXION".equals(e.codigo)) throw e;
            invalidar(user.getUid());
            throw new Fallo(401, "SESION_NO_VALIDA", null);
        }
        if (token == null) throw new Fallo(401, "SESION_NO_VALIDA", null);
        comprobarCuenta(user.getUid());
        return "Bearer " + token;
    }

    private <T> T cuerpo(Response<T> respuesta) throws IOException, Fallo {
        if (respuesta.isSuccessful() && respuesta.body() != null) return respuesta.body();
        Problema problema = null;
        try (ResponseBody body = respuesta.errorBody()) {
            if (body != null) problema = gson.fromJson(body.charStream(), Problema.class);
        } catch (JsonParseException ignored) { }
        Fallo fallo = new Fallo(respuesta.code(), problema == null ? null : problema.codigo, problema == null ? null : problema.title);
        fallo.esperaMs = demora(respuesta.headers().get("Retry-After"));
        if (fallo.bloqueaCuenta()) invalidar(uid());
        throw fallo;
    }

    private static <T> T esperar(com.google.android.gms.tasks.Task<T> tarea) throws Fallo, InterruptedException {
        try {
            return Tasks.await(tarea, 12, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof com.google.firebase.FirebaseNetworkException)
                throw new Fallo(0, "SIN_CONEXION", null);
            if (e.getCause() instanceof com.google.firebase.auth.FirebaseAuthException)
                throw new Fallo(400, ((com.google.firebase.auth.FirebaseAuthException)e.getCause()).getErrorCode(), null);
            throw new Fallo(400, "FIREBASE_ERROR", null);
        } catch (TimeoutException e) {
            throw new Fallo(0, "SIN_CONEXION", null);
        }
    }

    private static void cerrarError(ResponseBody body) { if (body != null) body.close(); }

    private static long demora(String cabecera) {
        if (cabecera == null) return 0;
        try {
            return TimeUnit.SECONDS.toMillis(Math.max(0, Long.parseLong(cabecera)));
        } catch (NumberFormatException e) {
            try {
                return Math.max(0, Duration.between(Instant.now(),
                        ZonedDateTime.parse(cabecera, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()).toMillis());
            } catch (DateTimeParseException | ArithmeticException ignorado) {
                return 0;
            }
        }
    }

    private void invalidar(String uid) {
        if (uid == null) return;
        synchronized (SERIAL) {
            try (InventarioDb db = new InventarioDb(context, uid)) { db.invalidar(); }
        }
    }

    public static boolean permiteCompensar(Acceso acceso) {
        return acceso.permite("INVENTARIO.COMPENSAR_MOVIMIENTO") && acceso.permite(TODOS) &&
                acceso.permite("INVENTARIO.REGISTRAR_AJUSTE") && acceso.permite(STOCK);
    }

    public static final class Copia {
        public final Acceso acceso;
        public final List<Producto> productos;
        public final List<Intento> intentos;
        public final String obtenida;
        public final Negocio negocio;
        Copia(Acceso acceso, List<Producto> productos, List<Intento> intentos, String obtenida, Negocio negocio) {
            this.acceso = acceso;
            this.productos = productos;
            this.intentos = intentos;
            this.obtenida = obtenida;
            this.negocio = negocio;
        }
    }

    public static final class Fallo extends Exception {
        public final int estado;
        public final String codigo, titulo;
        private long esperaMs;
        Fallo(int estado, String codigo, String titulo) { this.estado = estado; this.codigo = codigo; this.titulo = titulo; }
        public boolean bloqueaCuenta() {
            return estado == 401 || "CUENTA_SIN_VINCULAR".equals(codigo) || "CUENTA_NO_ACTIVA".equals(codigo) ||
                    "CONFIGURACION_INICIAL_PENDIENTE".equals(codigo);
        }
    }
}

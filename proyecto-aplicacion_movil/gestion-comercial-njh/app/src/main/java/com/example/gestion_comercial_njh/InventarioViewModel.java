package com.example.gestion_comercial_njh;

import android.app.Application;
import android.database.sqlite.SQLiteException;
import android.os.Handler;
import android.os.Looper;
import android.net.Uri;
import android.graphics.Bitmap;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.gestion_comercial_njh.data.InventarioRepository;
import com.example.gestion_comercial_njh.data.SincronizarWorker;

import java.io.IOException;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.example.gestion_comercial_njh.data.Contrato.*;

public final class InventarioViewModel extends AndroidViewModel {
    enum Pantalla { ACCESO, PROPIETARIO, ESTADO, ROLES, NEGOCIO_INICIAL, COMPLETO, CATALOGO, PRODUCTO, MOVIMIENTO, RESULTADO,
        KARDEX, NUEVO, GESTION_CATALOGO, IMAGENES, PREFERENCIAS, TRABAJADORES, DASHBOARD, REPORTES,
        AUDITORIA, EVENTO, NEGOCIO, MAPA, DESTINO, VENTAS }

    static final class Estado {
        Pantalla pantalla = Pantalla.ACCESO;
        boolean ocupado, enLinea, retomando, verificarCorreo, cargaCatalogo, errorCatalogo;
        boolean registroTrabajador, sesionVencida;
        String inicio, error, destino = "INVENTARIO", operacion, consulta = "";
        int categoria;
        boolean descendente;
        long producto;
        Acceso acceso;
        InventarioRepository.Copia copia;
        List<Rol> roles = Collections.emptyList();
        List<Categoria> categorias = Collections.emptyList();
        List<Confirmado> confirmados;
        Long siguiente;
        Confirmado compensacion;
        Concepto conceptoBorrador;
        Long revisionBorrador;
        List<Trabajador> trabajadores;
        boolean cargaTrabajadores;
        String errorTrabajadores;
        final List<Rol> rolesIniciales = new ArrayList<>();
        List<Rol> rolesAsignables = Collections.emptyList();
        Negocio negocioInicial = new Negocio();
        String imagotipoBorrador;
        Dashboard dashboard;
        List<MetodoPago> metodosPago;
        final java.util.Map<Long, Integer> lineasVenta = new java.util.LinkedHashMap<>();
        int metodoPago;
        NuevaVenta ventaPendiente;
        Venta ventaConfirmada;
        BoletaBeta boletaBeta;
        List<FilaStock> reporteStock;
        List<Confirmado> reporteMovimientos;
        Long cursorReporte, productoReporte;
        String desdeReporte, hastaReporte;
        boolean modoStock = true, filtroAplicado, errorReporte;
        List<Evento> eventos;
        Long cursorEventos;
        Evento evento;
        GestionCatalogo gestion;
        Detalle detalle;
        Detalle editar;
        List<Imagen> imagenes;
        long imagenSeleccionada;
        Bitmap imagenVisible;
        CargaImagen cargaImagen;

        boolean permite(String permiso) { return acceso != null && acceso.permite(permiso); }
        Producto producto() {
            if (copia != null) for (Producto p : copia.productos) if (p.idProducto == producto) return p;
            return null;
        }
        Intento intento() {
            if (copia != null && operacion != null)
                for (Intento i : copia.intentos) if (operacion.equals(i.movimiento.idOperacionMovil)) return i;
            return null;
        }
    }

    static final class CargaImagen {
        final String uuid = UUID.randomUUID().toString();
        final byte[] datos;
        final Bitmap vistaPrevia;

        CargaImagen(byte[] datos, Bitmap vistaPrevia) {
            this.datos = datos;
            this.vistaPrevia = vistaPrevia;
        }
    }

    private final MutableLiveData<Estado> cambios;
    private final Estado estado = new Estado();
    private final InventarioRepository repository;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean iniciado, cargando, revisando, consultandoCorreo;

    private final androidx.lifecycle.SavedStateHandle borrador;
    private SolicitudReportePdf solicitudReportePdf;

    public InventarioViewModel(@NonNull Application app, @NonNull androidx.lifecycle.SavedStateHandle borrador) {
        super(app);
        this.borrador = borrador;
        repository = new InventarioRepository(app);
        cambios = new MutableLiveData<>(estado);
    }
    LiveData<Estado> cambios() { return cambios; }
    Estado estado() { return estado; }

    private static final class ClaveEnMemoria {
        final Pantalla pantalla;
        final char[] texto;
        final int inicio, fin;

        ClaveEnMemoria(Pantalla pantalla, char[] texto, int inicio, int fin) {
            this.pantalla = pantalla;
            this.texto = texto;
            this.inicio = inicio;
            this.fin = fin;
        }
    }
    private ClaveEnMemoria claveParaTema;

    void conservarClaveParaTema(Pantalla pantalla, android.widget.EditText campo) {
        borrarClaveParaTema();
        var texto = campo.getText();
        if (texto == null || texto.length() == 0) return;
        var caracteres = new char[texto.length()];
        texto.getChars(0, texto.length(), caracteres, 0);
        claveParaTema = new ClaveEnMemoria(pantalla, caracteres, campo.getSelectionStart(), campo.getSelectionEnd());
    }

    void restaurarClaveTrasTema(Pantalla pantalla, android.widget.EditText campo) {
        var clave = claveParaTema;
        if (clave == null) return;
        try {
            if (pantalla != clave.pantalla || campo == null || !campo.isShown()) return;
            campo.setText(java.nio.CharBuffer.wrap(clave.texto), android.widget.TextView.BufferType.EDITABLE);
            if (clave.inicio >= 0 && clave.fin >= 0 && clave.inicio <= campo.length() && clave.fin <= campo.length())
                campo.setSelection(clave.inicio, clave.fin);
        } finally {
            borrarClaveParaTema();
        }
    }

    private void borrarClaveParaTema() {
        if (claveParaTema != null) java.util.Arrays.fill(claveParaTema.texto, '\0');
        claveParaTema = null;
    }

    void iniciar() {
        if (iniciado) return;
        iniciado = true;
        consultarAcceso();
    }

    void consultarAcceso() {
        ejecutar(() -> {
            if (repository.uid() != null) {
                try {
                    return resolverAcceso();
                } catch (InventarioRepository.Fallo fallo) {
                    if (repository.uid() != null) throw fallo;
                }
            }
            String inicial = repository.estadoInicial();
            return () -> {
                estado.enLinea = true;
                estado.inicio = inicial;
                estado.registroTrabajador = false;
                estado.acceso = null;
                estado.copia = null;
                if (!repository.authDisponible()) {
                    estado.error = "FIREBASE_SIN_CONFIGURAR";
                    estado.pantalla = Pantalla.ACCESO;
                } else if ("REGISTRO_HABILITADO".equals(inicial)) {
                    prepararRegistro(false);
                } else {
                    estado.pantalla = Pantalla.ACCESO;
                }
            };
        }, this::falloAcceso);
    }

    void reintentarInicio() {
        if (estado.pantalla == Pantalla.ACCESO && estado.inicio == null && "SIN_CONEXION".equals(estado.error))
            consultarAcceso();
    }

    void registro(boolean retomar) {
        if (estado.ocupado || (!"REGISTRO_HABILITADO".equals(estado.inicio) &&
                !"PROPIETARIO_REGISTRADO".equals(estado.inicio))) return;
        estado.registroTrabajador = "PROPIETARIO_REGISTRADO".equals(estado.inicio);
        prepararRegistro(retomar);
        emitir();
    }

    private void prepararRegistro(boolean retomar) {
        estado.retomando = retomar;
        estado.verificarCorreo = retomar && repository.uid() != null;
        estado.error = null;
        estado.pantalla = Pantalla.PROPIETARIO;
    }

    void autenticar(String correo, String clave) {
        estado.sesionVencida = false;
        ejecutar(() -> {
            if (BuildConfig.AUTENTICACION_LOCAL) repository.autenticarLocal(correo, clave, null, false);
            else repository.autenticar(correo, clave, false);
            return resolverAcceso();
        }, this::falloAcceso);
    }

    void recuperarClave(String correo, Runnable confirmado) {
        estado.sesionVencida = false;
        ejecutar(() -> {
            repository.enviarRecuperacion(correo);
            return confirmado;
        }, error -> estado.error = error);
    }

    void autenticarPropietario(String correo, String clave, String nombres, String apellidos) {
        boolean crear = !estado.retomando;
        boolean trabajador = estado.registroTrabajador;
        ejecutar(() -> {
            if (BuildConfig.AUTENTICACION_LOCAL) {
                repository.autenticarLocal(correo, clave, crear ? new Vinculo(nombres, apellidos) : null, trabajador);
                return resolverAcceso();
            }
            repository.autenticar(correo, clave, crear);
            return () -> guardarNombreRegistro(nombres, apellidos);
        }, error -> {
            estado.error = error;
            if (repository.uid() != null) {
                guardarDatosNombre(nombres, apellidos);
                estado.verificarCorreo = true;
            }
        });
    }

    boolean tieneNombreRegistro() {
        String uid = repository.uid();
        return uid != null && uid.equals(borrador.get("registro_uid"))
                && borrador.get("registro_nombres") != null && borrador.get("registro_apellidos") != null;
    }

    boolean esperandoVerificacion() {
        return !BuildConfig.AUTENTICACION_LOCAL && estado.pantalla == Pantalla.PROPIETARIO && estado.verificarCorreo && tieneNombreRegistro()
                && (estado.error == null || "SIN_CONEXION".equals(estado.error));
    }

    private void guardarDatosNombre(String nombres, String apellidos) {
        borrador.remove("propietario_nombre");
        borrador.set("registro_uid", repository.uid());
        borrador.set("registro_nombres", nombres);
        borrador.set("registro_apellidos", apellidos);
    }

    private void limpiarNombreRegistro() {
        borrador.remove("propietario_nombre");
        borrador.remove("registro_uid");
        borrador.remove("registro_nombres");
        borrador.remove("registro_apellidos");
    }

    void guardarNombreRegistro(String nombres, String apellidos) {
        guardarDatosNombre(nombres, apellidos);
        estado.verificarCorreo = true;
        emitir();
        revisarVerificacion();
    }

    void revisarVerificacion() {
        String uid = repository.uid();
        if (!esperandoVerificacion() || estado.ocupado || consultandoCorreo || uid == null) return;
        consultandoCorreo = true;
        executor.execute(() -> {
            boolean verificado = false;
            try {
                verificado = repository.correoVerificado();
            } catch (InventarioRepository.Fallo e) {
                Log.d("NJH", "No se pudo consultar la verificación de correo");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            boolean resultado = verificado;
            main.post(() -> {
                consultandoCorreo = false;
                if (resultado && esperandoVerificacion() && uid.equals(repository.uid()))
                    vincularPropietario(new Vinculo(borrador.get("registro_nombres"), borrador.get("registro_apellidos")));
            });
        });
    }

    private void vincularPropietario(Vinculo nombre) {
        boolean trabajador = estado.registroTrabajador;
        ejecutar(() -> {
            repository.vincular(nombre, trabajador);
            Runnable acceso = resolverAcceso();
            return () -> {
                limpiarNombreRegistro();
                estado.verificarCorreo = false;
                acceso.run();
            };
        }, e -> estado.error = e);
    }

    void reenviar() {
        ejecutar(() -> {
            repository.reenviarVerificacion();
            return () -> {};
        }, e -> estado.error = e);
    }

    void configurar(Configuracion configuracion, Runnable guardarMarca) {
        ejecutar(() -> {
            Acceso acceso = repository.configurar(configuracion);
            return () -> {
                estado.acceso = acceso;
                estado.rolesIniciales.clear();
                estado.negocioInicial = new Negocio();
                estado.imagotipoBorrador = null;
                guardarMarca.run();
                estado.pantalla = Pantalla.COMPLETO;
            };
        }, e -> estado.error = e);
    }

    void entrarPanel() {
        var opciones = estado.acceso.opcionesMenu;
        for (String codigo : new String[]{"DASHBOARD", "INVENTARIO"}) {
            if (opciones.stream().anyMatch(o -> o.codigo.equals(codigo) && (!o.requiereConexion || estado.enLinea))) {
                destino(codigo);
                return;
            }
        }
        for (Opcion o : opciones) if (!o.requiereConexion || estado.enLinea) { destino(o.codigo); return; }
        ir(Pantalla.DESTINO);
    }

    void destino(String codigo) {
        if (estado.ocupado) return;
        estado.destino = codigo;
        switch (codigo) {
            case "INVENTARIO": ir(Pantalla.CATALOGO); break;
            case "VENTAS":
                estado.ventaPendiente = repository.ventaPendiente();
                estado.ventaConfirmada = repository.ventaConfirmada();
                ir(Pantalla.VENTAS);
                cargarMetodosPago();
                break;
            case "CONFIGURACION": ir(Pantalla.PREFERENCIAS); break;
            case "USUARIOS":
                estado.trabajadores = null;
                estado.errorTrabajadores = null;
                ir(Pantalla.TRABAJADORES);
                if (estado.enLinea) trabajadores();
                break;
            case "DASHBOARD":
                estado.dashboard = null;
                ir(Pantalla.DASHBOARD);
                if (estado.enLinea) dashboard();
                break;
            case "REPORTES":
                estado.modoStock = estado.permite("REPORTES.CONSULTAR_STOCK") && estado.permite(STOCK);
                estado.filtroAplicado = false;
                estado.reporteStock = null;
                estado.reporteMovimientos = null;
                estado.cursorReporte = null;
                estado.productoReporte = null;
                estado.desdeReporte = null;
                estado.hastaReporte = null;
                ir(Pantalla.REPORTES);
                break;
            case "AUDITORIA":
                estado.eventos = null;
                estado.cursorEventos = null;
                ir(Pantalla.AUDITORIA);
                if (estado.enLinea) eventos(false);
                break;
            default: ir(Pantalla.DESTINO);
        }
        if (!estado.enLinea || estado.permite(CATALOGO)) refrescar();
    }

    void dashboard() {
        if (!estado.enLinea || !estado.permite("DASHBOARD.CONSULTAR")) return;
        ejecutar(() -> {
            Dashboard dashboard = repository.dashboard();
            return () -> estado.dashboard = dashboard;
        }, e -> estado.error = e);
    }

    void cargarMetodosPago() {
        if (!estado.enLinea || !estado.permite(Concepto.SALIDA_VENTA.permiso)) return;
        ejecutar(() -> {
            var metodos = repository.metodosPago();
            return () -> estado.metodosPago = metodos;
        }, error -> estado.error = error);
    }

    void actualizarVistaActiva() {
        if (estado.ocupado || cargando) return;
        switch (estado.pantalla) {
            case VENTAS:
                if (estado.ventaPendiente != null && estado.enLinea) registrarVenta();
                else if (estado.ventaConfirmada == null) {
                    if (estado.metodosPago == null && estado.enLinea) cargarMetodosPago();
                    else refrescar(false);
                }
                break;
            case REPORTES:
                if (!estado.enLinea) refrescar(false);
                else actualizarReporte(false);
                break;
            case RESULTADO:
                var intento = estado.intento();
                if (!estado.enLinea) refrescar(false);
                else if (intento != null && "CONFIRMACION_PENDIENTE".equals(intento.estado)) reintentar();
                break;
            case TRABAJADORES:
                if (!estado.enLinea) refrescar(false);
                else trabajadores();
                break;
            default: break;
        }
    }

    void lineaVenta(long id, int cantidad) {
        if (estado.ocupado || estado.ventaPendiente != null || estado.ventaConfirmada != null) return;
        if (cantidad == 0) estado.lineasVenta.remove(id);
        else if (estado.lineasVenta.size() < 100 || estado.lineasVenta.containsKey(id))
            estado.lineasVenta.put(id, cantidad);
        emitir();
    }

    void registrarVenta() {
        if (estado.ocupado || !estado.enLinea || !estado.permite(Concepto.SALIDA_VENTA.permiso)) return;
        var pedido = estado.ventaPendiente;
        if (pedido == null) {
            if (estado.lineasVenta.isEmpty() || estado.metodoPago == 0) return;
            var lineas = new ArrayList<LineaVenta>();
            estado.lineasVenta.forEach((producto, cantidad) -> lineas.add(new LineaVenta(producto, cantidad)));
            pedido = new NuevaVenta(UUID.randomUUID().toString(), estado.metodoPago, lineas);
        }
        var solicitud = pedido;
        ejecutar(() -> {
            Venta venta = repository.registrarVenta(solicitud);
            return () -> {
                estado.ventaConfirmada = venta;
                estado.boletaBeta = null;
                estado.ventaPendiente = null;
                estado.lineasVenta.clear();
                estado.metodoPago = 0;
                refrescar();
            };
        }, error -> {
            estado.ventaPendiente = repository.ventaPendiente();
            estado.error = error;
        });
    }

    void nuevaVenta() {
        ejecutar(() -> {
            repository.reconocerVenta();
            return () -> {
                estado.ventaConfirmada = null;
                estado.boletaBeta = null;
            };
        }, error -> estado.error = error);
    }

    void boletaBeta(boolean enviar, java.util.function.Consumer<String> abrir) {
        if (estado.ocupado || !estado.enLinea || estado.ventaConfirmada == null ||
                !estado.ventaConfirmada.boletaBetaDisponible) return;
        int idVenta = estado.ventaConfirmada.idVenta;
        ejecutar(() -> {
            var boleta = repository.prepararBoleta(idVenta);
            if (enviar) {
                var procesada = repository.procesarBoleta(idVenta, boleta.idBoletaVenta);
                return () -> estado.boletaBeta = procesada;
            }
            String url = repository.enlaceBoleta(idVenta, boleta.idBoletaVenta);
            return () -> {
                estado.boletaBeta = boleta;
                if (estado.pantalla == Pantalla.VENTAS) abrir.accept(url);
            };
        }, error -> estado.error = error);
    }

    private boolean consultandoReporte;
    private int revisionReporte;

    void filtrosReporte(boolean stock, Long producto, String desde, String hasta) {
        if (estado.filtroAplicado && estado.modoStock == stock &&
                java.util.Objects.equals(estado.productoReporte, producto) &&
                java.util.Objects.equals(estado.desdeReporte, desde) &&
                java.util.Objects.equals(estado.hastaReporte, hasta)) return;
        revisionReporte++;
        estado.modoStock = stock;
        estado.productoReporte = producto;
        estado.desdeReporte = desde;
        estado.hastaReporte = hasta;
        estado.reporteStock = null;
        estado.reporteMovimientos = null;
        estado.cursorReporte = null;
        estado.errorReporte = false;
        estado.filtroAplicado = true;
        emitir();
        actualizarReporte(false);
    }

    void detalleVenta(java.util.function.Consumer<Venta> mostrar) {
        Venta venta = estado.ventaConfirmada;
        if (venta == null) return;
        if (venta.lineas != null && !venta.lineas.isEmpty()) {
            mostrar.accept(venta);
            return;
        }
        ejecutar(() -> {
            Venta detalle = repository.consultarVenta(venta.idVenta);
            return () -> {
                if (estado.pantalla != Pantalla.VENTAS || estado.ventaConfirmada != venta) return;
                estado.ventaConfirmada = detalle;
                mostrar.accept(detalle);
            };
        }, error -> estado.error = error);
    }

    void actualizarReporte(boolean mas) {
        boolean stock = estado.modoStock;
        if (!estado.filtroAplicado || consultandoReporte || estado.ocupado || !estado.enLinea ||
                estado.pantalla != Pantalla.REPORTES || (stock
                ? !estado.permite("REPORTES.CONSULTAR_STOCK") || !estado.permite(STOCK)
                : !estado.permite("REPORTES.CONSULTAR_MOVIMIENTOS"))) return;
        Long producto = estado.productoReporte;
        String desde = estado.desdeReporte, hasta = estado.hastaReporte;
        Long inicio = mas ? estado.cursorReporte : null;
        if (mas && inicio == null) return;
        int objetivo = mas ? 1 : stock ? (estado.reporteStock == null ? 1 : estado.reporteStock.size())
                : (estado.reporteMovimientos == null ? 1 : estado.reporteMovimientos.size());
        int revision = revisionReporte;
        consultandoReporte = true;
        executor.execute(() -> {
            var filasStock = new ArrayList<FilaStock>();
            var filasMovimientos = new ArrayList<Confirmado>();
            Long cursor = inicio;
            boolean fallo = false;
            try {
                do {
                    if (stock) {
                        EstadoStock pagina = repository.reporteStock(producto, cursor);
                        filasStock.addAll(pagina.productos);
                        cursor = pagina.siguiente;
                    } else {
                        Historial pagina = repository.reporteMovimientos(producto, desde, hasta, cursor);
                        filasMovimientos.addAll(pagina.movimientos);
                        cursor = pagina.siguiente;
                    }
                } while (cursor != null && filasStock.size() + filasMovimientos.size() < objetivo);
            } catch (IOException | InventarioRepository.Fallo e) {
                fallo = true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            Long siguiente = cursor;
            boolean error = fallo;
            main.post(() -> {
                consultandoReporte = false;
                if (estado.pantalla != Pantalla.REPORTES || revision != revisionReporte) {
                    if (estado.pantalla == Pantalla.REPORTES) actualizarReporte(false);
                    return;
                }
                estado.errorReporte = error;
                if (!error) {
                    estado.cursorReporte = siguiente;
                    if (stock) {
                        if (mas && estado.reporteStock != null) filasStock.addAll(0, estado.reporteStock);
                        estado.reporteStock = filasStock;
                    } else {
                        if (mas && estado.reporteMovimientos != null) filasMovimientos.addAll(0, estado.reporteMovimientos);
                        estado.reporteMovimientos = filasMovimientos;
                    }
                }
                emitir();
            });
        });
    }

    boolean puedeExportarReporte(boolean stock, Long producto, String desde, String hasta) {
        if (estado.pantalla != Pantalla.REPORTES || estado.ocupado || !estado.enLinea || estado.errorReporte ||
                !estado.filtroAplicado || estado.modoStock != stock ||
                !java.util.Objects.equals(estado.productoReporte, producto) ||
                !java.util.Objects.equals(estado.desdeReporte, desde) ||
                !java.util.Objects.equals(estado.hastaReporte, hasta)) return false;
        return stock ? estado.permite("REPORTES.CONSULTAR_STOCK") && estado.permite(STOCK) &&
                estado.reporteStock != null && !estado.reporteStock.isEmpty()
                : estado.permite("REPORTES.CONSULTAR_MOVIMIENTOS") &&
                estado.reporteMovimientos != null && !estado.reporteMovimientos.isEmpty();
    }

    void reportePdf(boolean stock, Long producto, String desde, String hasta, java.util.function.Consumer<String> abrir,
                    Runnable avisarSinDatos) {
        if (!puedeExportarReporte(stock, producto, desde, hasta)) return;
        String tipo = stock ? "STOCK" : "MOVIMIENTOS";
        if (solicitudReportePdf == null || !solicitudReportePdf.coincide(tipo, producto, desde, hasta))
            solicitudReportePdf = new SolicitudReportePdf(UUID.randomUUID().toString(), tipo, producto, desde, hasta);
        var solicitud = solicitudReportePdf;
        ejecutar(() -> {
            String url = repository.reportePdf(solicitud);
            return () -> {
                solicitudReportePdf = null;
                if (estado.pantalla == Pantalla.REPORTES) abrir.accept(url);
            };
        }, error -> {
            if ("REPORTE_SIN_DATOS".equals(error)) {
                solicitudReportePdf = null;
                if (estado.pantalla == Pantalla.REPORTES && solicitud.coincide(estado.modoStock ? "STOCK" : "MOVIMIENTOS",
                        estado.productoReporte, estado.desdeReporte, estado.hastaReporte)) {
                    if (stock) estado.reporteStock = Collections.emptyList();
                    else estado.reporteMovimientos = Collections.emptyList();
                    estado.cursorReporte = null;
                    actualizarReporte(false);
                    avisarSinDatos.run();
                }
            } else estado.error = error;
        });
    }

    void eventos(boolean mas) {
        if (!estado.enLinea || !estado.permite("AUDITORIA.CONSULTAR")) return;
        Long cursor = mas ? estado.cursorEventos : null;
        ejecutar(() -> {
            Eventos pagina = repository.eventos(cursor);
            return () -> {
                if (cursor == null || estado.eventos == null) estado.eventos = new ArrayList<>();
                estado.eventos.addAll(pagina.eventos);
                estado.cursorEventos = pagina.siguiente;
            };
        }, e -> estado.error = e);
    }

    void evento(long id) {
        if (!estado.enLinea || !estado.permite("AUDITORIA.CONSULTAR")) return;
        ejecutar(() -> {
            Evento evento = repository.evento(id);
            return () -> { estado.evento = evento; estado.pantalla = Pantalla.EVENTO; };
        }, e -> estado.error = e);
    }

    void editarNegocio(Negocio negocio, Runnable guardarMarca) {
        if (!estado.enLinea || !estado.permite("NEGOCIO.EDITAR")) return;
        ejecutar(() -> {
            var copia = repository.editarNegocio(negocio);
            return () -> { guardarMarca.run(); estado.pantalla = Pantalla.PREFERENCIAS; aplicarCopia(copia); };
        }, e -> estado.error = e);
    }

    void producto(long id) {
        if (estado.ocupado) return;
        estado.producto = id;
        estado.detalle = null;
        estado.imagenes = null;
        estado.imagenSeleccionada = 0;
        estado.imagenVisible = null;
        estado.cargaImagen = null;
        ir(Pantalla.PRODUCTO);
        if (estado.enLinea && estado.permite(CATALOGO)) leerDetalle(id);
    }

    private void leerDetalle(long id) {
        ejecutar(() -> {
            Detalle detalle = repository.detalle(id);
            return () -> estado.detalle = detalle;
        }, e -> estado.error = e);
    }

    void kardex() {
        if (estado.pantalla != Pantalla.KARDEX) {
            estado.confirmados = null;
            estado.siguiente = null;
            ir(Pantalla.KARDEX);
        }
        if (estado.enLinea) historial(false);
    }

    void historial(boolean siguiente) {
        if (!estado.enLinea || !estado.permite(PROPIO) && !estado.permite(TODOS)) return;
        long producto = estado.producto;
        Long antesDe = siguiente ? estado.siguiente : null;
        ejecutar(() -> {
            Historial historial = repository.historial(producto, antesDe);
            return () -> {
                if (antesDe == null || estado.confirmados == null) estado.confirmados = new ArrayList<>();
                estado.confirmados.addAll(historial.movimientos);
                estado.siguiente = historial.siguiente;
            };
        }, error -> estado.error = error);
    }

    void trabajadores() {
        if (estado.pantalla != Pantalla.TRABAJADORES || !estado.permite("USUARIOS.CONSULTAR") ||
                estado.ocupado || estado.cargaTrabajadores) return;
        String uid = estado.acceso.uid;
        boolean asignar = estado.permite("USUARIOS.ASIGNAR_ROL");
        estado.cargaTrabajadores = true;
        if (estado.trabajadores == null || estado.errorTrabajadores != null) emitir();
        executor.execute(() -> {
            Runnable resultado;
            try {
                var lista = repository.trabajadores();
                var roles = asignar ? repository.roles() : Collections.<Rol>emptyList();
                resultado = () -> {
                    estado.trabajadores = lista;
                    estado.rolesAsignables = roles;
                    estado.errorTrabajadores = null;
                };
            } catch (IOException e) {
                resultado = () -> estado.errorTrabajadores = "SIN_CONEXION";
            } catch (InventarioRepository.Fallo e) {
                resultado = () -> {
                    estado.errorTrabajadores = e.codigo == null ? "ERROR" : e.codigo;
                    if (e.bloqueaCuenta() || e.estado == 403) refrescar(false);
                };
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                Log.w("NJH", "No se pudieron consultar los usuarios", e);
                resultado = () -> estado.errorTrabajadores = "ERROR";
            }
            Runnable mostrar = resultado;
            main.post(() -> {
                estado.cargaTrabajadores = false;
                if (estado.pantalla != Pantalla.TRABAJADORES || !estado.permite("USUARIOS.CONSULTAR") ||
                        !uid.equals(estado.acceso.uid)) return;
                mostrar.run();
                emitir();
            });
        });
    }

    void rolesEditables(java.util.function.Consumer<RolesEditables> mostrar) {
        if (!estado.enLinea || estado.acceso == null || !estado.acceso.esPropietarioInicial) return;
        ejecutar(() -> {
            var datos = repository.rolesEditables();
            return () -> mostrar.accept(datos);
        }, e -> estado.error = e);
    }

    void editarRol(Rol rol, Runnable guardado) {
        if (!estado.enLinea || estado.acceso == null || !estado.acceso.esPropietarioInicial) return;
        ejecutar(() -> {
            repository.editarRol(rol);
            return guardado;
        }, e -> estado.error = e);
    }

    void gestionar(int id, String accion, String rol) {
        ejecutar(() -> {
            repository.gestionar(id, new CambioTrabajador(accion, rol));
            var lista = repository.trabajadores();
            return () -> estado.trabajadores = lista;
        }, error -> estado.error = error);
    }

    void formulario(Confirmado compensacion) {
        estado.compensacion = compensacion;
        estado.conceptoBorrador = null;
        estado.revisionBorrador = null;
        ir(Pantalla.MOVIMIENTO);
    }
    void ir(Pantalla pantalla) {
        if (estado.ocupado) return;
        estado.error = null;
        estado.pantalla = pantalla;
        emitir();
    }

    void nuevo() {
        ejecutar(() -> {
            var gestion = repository.gestionCatalogo();
            return () -> {
                prepararEdicion(gestion, null);
                estado.pantalla = Pantalla.NUEVO;
            };
        }, e -> estado.error = e);
    }

    void editarProducto() {
        long id = estado.producto;
        ejecutar(() -> {
            var gestion = repository.gestionCatalogo();
            var datos = repository.detalle(id);
            return () -> {
                prepararEdicion(gestion, datos);
                estado.pantalla = Pantalla.NUEVO;
            };
        }, e -> estado.error = e);
    }

    private void prepararEdicion(GestionCatalogo gestion, Detalle datos) {
        estado.gestion = gestion;
        estado.editar = datos;
        estado.categorias = new ArrayList<>();
        for (Categoria categoria : gestion.categorias) if (categoria.estaActiva) estado.categorias.add(categoria);
    }

    void gestionCatalogo() {
        if (!estado.enLinea || !estado.permite(CATALOGO)) return;
        if (estado.pantalla != Pantalla.GESTION_CATALOGO) {
            estado.gestion = null;
            ir(Pantalla.GESTION_CATALOGO);
        }
        ejecutar(() -> {
            GestionCatalogo datos = repository.gestionCatalogo();
            return () -> estado.gestion = datos;
        }, e -> estado.error = e);
    }

    void listarCategorias(java.util.function.Consumer<List<Categoria>> mostrar) {
        ejecutar(() -> {
            var categorias = repository.categorias();
            return () -> mostrar.accept(categorias);
        }, e -> {
            estado.error = e;
            mostrar.accept(java.util.Collections.emptyList());
        });
    }

    void editarCategoria(Integer id, String nombre) {
        cambiarCatalogo(() -> {
            if (id == null) repository.crearCategoria(nombre);
            else repository.editarCategoria(id, nombre);
        });
    }

    void estadoCategoria(int id, boolean activo) { cambiarCatalogo(() -> repository.estadoCategoria(id, activo)); }
    void estadoProducto(long id, boolean activo) {
        if (estado.pantalla == Pantalla.GESTION_CATALOGO) cambiarCatalogo(() -> repository.estadoProducto(id, activo));
        else ejecutar(() -> {
            repository.estadoProducto(id, activo);
            return () -> { estado.pantalla = Pantalla.CATALOGO; refrescar(); };
        }, e -> estado.error = e);
    }
    void guardarAtributo(Integer id, Atributo datos) { cambiarCatalogo(() -> repository.guardarAtributo(id, datos)); }
    void vinculo(int categoria, int atributo, Boolean obligatorio) {
        cambiarCatalogo(() -> repository.vinculo(categoria, atributo, obligatorio));
    }

    private interface CambioCatalogo { void guardar() throws IOException, InventarioRepository.Fallo, InterruptedException; }
    private void cambiarCatalogo(CambioCatalogo cambio) {
        if (!estado.enLinea) return;
        ejecutar(() -> {
            cambio.guardar();
            GestionCatalogo datos = repository.gestionCatalogo();
            return () -> { estado.gestion = datos; refrescar(); };
        }, e -> estado.error = e);
    }

    void imagenes() {
        if (!estado.enLinea) return;
        if (estado.pantalla != Pantalla.IMAGENES) ir(Pantalla.IMAGENES);
        cargarListaImagenes();
    }

    void cargarListaImagenes() {
        if (!estado.permite("IMAGEN.CONSULTAR") || !estado.enLinea) return;
        long id = estado.producto;
        ejecutar(() -> {
            List<Imagen> imagenes = repository.imagenes(id);
            return () -> estado.imagenes = imagenes;
        }, e -> estado.error = e);
    }

    void verImagen(Imagen imagen, int objetivo) {
        if (!estado.enLinea || !estado.permite("IMAGEN.CONSULTAR")) return;
        long producto = estado.producto;
        estado.imagenSeleccionada = imagen.idImagen;
        ejecutar(() -> {
            Bitmap bitmap = repository.foto(repository.uid(), producto, imagen.idImagen, objetivo);
            return () -> estado.imagenVisible = bitmap;
        }, e -> {
            estado.imagenVisible = null;
            estado.error = e;
        });
    }

    void seleccionarImagen(Uri uri) {
        if (uri == null || !estado.enLinea || !estado.permite("IMAGEN.CARGAR")) return;
        ejecutar(() -> {
            byte[] datos = repository.leerImagen(uri);
            var carga = new CargaImagen(datos, InventarioRepository.decodificarImagen(datos, 768));
            return () -> estado.cargaImagen = carga;
        }, e -> estado.error = e);
    }

    void subirImagen() {
        CargaImagen carga = estado.cargaImagen;
        if (!estado.enLinea || !estado.permite("IMAGEN.CARGAR") || carga == null) return;
        long producto = estado.producto;
        ejecutar(() -> {
            repository.cargarImagen(producto, carga.uuid, carga.datos);
            return () -> {
                estado.cargaImagen = null;
                cargarListaImagenes();
                refrescar();
            };
        }, e -> estado.error = e);
    }

    void retirarImagen(long imagen) {
        if (!estado.enLinea || !estado.permite("IMAGEN.RETIRAR")) return;
        long producto = estado.producto;
        ejecutar(() -> {
            repository.retirarImagen(producto, imagen);
            return () -> {
                estado.imagenVisible = null;
                estado.imagenSeleccionada = 0;
                cargarListaImagenes();
                refrescar();
            };
        }, e -> estado.error = e);
    }

    void crearProducto(AltaProducto entrada) {
        Detalle editar = estado.editar;
        ejecutar(() -> {
            if (editar == null) repository.crearProducto(entrada);
            else repository.editarProducto(editar.idProducto, entrada);
            Detalle actualizado = editar == null ? null : repository.detalle(editar.idProducto);
            return () -> {
                estado.detalle = actualizado;
                estado.pantalla = editar == null ? Pantalla.CATALOGO : Pantalla.PRODUCTO;
                refrescar();
            };
        }, e -> estado.error = e);
    }

    void movimiento(Concepto concepto, int cantidad, String motivo, Long revision) {
        Producto producto = estado.producto();
        if (producto == null || cantidad <= 0 || !estado.permite(concepto.permiso) ||
                (!estado.enLinea && !concepto.automatico)) return;
        Movimiento m = new Movimiento();
        m.idOperacionMovil = UUID.randomUUID().toString();
        m.idProducto = producto.idProducto;
        m.codigoConcepto = concepto.name();
        m.cantidad = cantidad;
        m.motivo = motivo.isEmpty() ? null : motivo;
        m.revisionStockEsperada = revision;
        m.idMovimientoReferencia = estado.compensacion == null ? null : estado.compensacion.idMovimiento;
        boolean online = estado.enLinea;
        boolean automatico = concepto.automatico && m.idMovimientoReferencia == null;
        ejecutar(() -> {
            repository.guardar(m);
            InventarioRepository.Copia copia = repository.copia(null);
            if (automatico) SincronizarWorker.programar(getApplication(), repository.uid());
            return () -> {
                estado.copia = copia;
                estado.operacion = m.idOperacionMovil;
                estado.pantalla = Pantalla.RESULTADO;
                if (online && !automatico) reintentar();
            };
        }, e -> estado.error = e);
    }

    void resultado(String uuid) { estado.operacion = uuid; ir(Pantalla.RESULTADO); }

    void reintentar() {
        if (!estado.enLinea || estado.operacion == null) return;
        String operacion = estado.operacion;
        ejecutar(() -> {
            repository.sincronizar(repository.uid(), operacion);
            var copia = repository.copia(null);
            return () -> aplicarCopia(copia);
        }, error -> {
            estado.error = error;
            recargarCopia();
        });
    }

    void reiniciarPruebas(Runnable limpiarMarca, java.util.function.Consumer<String> mostrarError) {
        ejecutar(() -> {
            String inicial = repository.reiniciarPruebas();
            return () -> {
                limpiarSesion();
                estado.rolesIniciales.clear();
                estado.negocioInicial = new Negocio();
                estado.imagotipoBorrador = null;
                estado.inicio = inicial;
                estado.registroTrabajador = false;
                if ("REGISTRO_HABILITADO".equals(inicial)) {
                    limpiarMarca.run();
                    prepararRegistro(false);
                }
            };
        }, mostrarError::accept);
    }

    void cerrar() { cerrar(false); }

    void cerrarInactivo() { cerrar(true); }

    private void cerrar(boolean porInactividad) {
        ejecutar(() -> {
            repository.cerrarSesion();
            return () -> {
                limpiarSesion();
                estado.sesionVencida = porInactividad;
                consultarAcceso();
            };
        }, e -> estado.error = e);
    }

    private void limpiarSesion() {
        estado.acceso = null;
        estado.copia = null;
        estado.consulta = "";
        estado.categoria = 0;
        estado.operacion = null;
        estado.producto = 0;
        estado.detalle = null;
        estado.imagenes = null;
        estado.imagenVisible = null;
        estado.cargaImagen = null;
        estado.verificarCorreo = false;
        estado.metodosPago = null;
        estado.lineasVenta.clear();
        estado.metodoPago = 0;
        estado.ventaPendiente = null;
        estado.ventaConfirmada = null;
        estado.boletaBeta = null;
        estado.trabajadores = null;
        estado.rolesAsignables = Collections.emptyList();
        estado.errorTrabajadores = null;
        solicitudReportePdf = null;
        limpiarNombreRegistro();
        estado.pantalla = Pantalla.ACCESO;
    }

    void conexion(boolean disponible) {
        if (disponible && iniciado) reintentarInicio();
        if (!iniciado || repository.uid() == null || estado.pantalla == Pantalla.PROPIETARIO) return;
        if (disponible && !estado.enLinea) {
            if (estado.pantalla == Pantalla.ESTADO) consultarAcceso();
            else if (estado.acceso != null && estado.acceso.activo()) refrescar();
        }
        if (!disponible && estado.enLinea && estado.acceso != null && estado.acceso.activo()) {
            estado.enLinea = false;
            emitir();
            recargarCopia();
        }
    }

    void refrescar() {
        refrescar(true);
    }

    private void refrescar(boolean visible) {
        if (cargando) return;
        cargando = true;
        if (visible) {
            estado.cargaCatalogo = true;
            estado.errorCatalogo = false;
            emitir();
        }
        executor.execute(() -> {
            boolean enLinea = true;
            boolean error = false;
            try {
                if (repository.sincronizar(repository.uid(), null))
                    SincronizarWorker.programar(getApplication(), repository.uid());
            } catch (InventarioRepository.Fallo e) {
                enLinea = e.estado != 0;
                error = true;
            } catch (IOException e) {
                enLinea = false;
                error = true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                Log.w("NJH", "No se pudo actualizar la copia local", e);
                error = true;
            }
            var copia = repository.copia(null);
            boolean conectada = enLinea, fallo = error;
            main.post(() -> {
                cargando = false;
                estado.cargaCatalogo = false;
                estado.errorCatalogo = fallo;
                boolean recuperada = conectada && !fallo && !estado.enLinea;
                estado.enLinea = conectada;
                aplicarCopia(copia);
                if (recuperada && estado.acceso != null) {
                    switch (estado.pantalla) {
                        case VENTAS: cargarMetodosPago(); break;
                        case DASHBOARD: dashboard(); break;
                        case AUDITORIA: eventos(false); break;
                        case TRABAJADORES: trabajadores(); break;
                    }
                }
            });
        });
    }

    void recargarCopia() {
        if (revisando || estado.acceso == null || !estado.acceso.activo() || estado.pantalla == Pantalla.COMPLETO) return;
        revisando = true;
        executor.execute(() -> {
            var copia = repository.copia(null);
            main.post(() -> { revisando = false; aplicarCopia(copia); });
        });
    }

    private void aplicarCopia(InventarioRepository.Copia copia) {
        if (estado.acceso == null || !estado.acceso.activo() || estado.pantalla == Pantalla.COMPLETO) return;
        estado.copia = copia;
        if (copia.acceso == null || !copia.acceso.uid.equals(estado.acceso.uid)) {
            estado.acceso = null;
            estado.pantalla = Pantalla.ESTADO;
            estado.error = "VALIDAR";
        } else {
            boolean alcanceKardexCambio = estado.permite(TODOS) != copia.acceso.permite(TODOS) ||
                    estado.permite(PROPIO) != copia.acceso.permite(PROPIO);
            copia.acceso.roles = estado.acceso.roles;
            estado.acceso = copia.acceso;
            if (alcanceKardexCambio) {
                estado.confirmados = null;
                estado.siguiente = null;
            }
            if (estado.pantalla == Pantalla.TRABAJADORES && !estado.permite("USUARIOS.CONSULTAR")) {
                estado.trabajadores = null;
                estado.pantalla = Pantalla.DESTINO;
            }
            if (estado.acceso.opcionesMenu.stream().noneMatch(o -> o.codigo.equals(estado.destino))) {
                estado.pantalla = Pantalla.DESTINO;
                estado.error = "PERMISO_INSUFICIENTE";
            }
            if (!estado.permite("AUDITORIA.CONSULTAR")) { estado.eventos = null; estado.evento = null; }
            if (!estado.permite("DASHBOARD.CONSULTAR") ||
                    estado.dashboard != null && estado.dashboard.existencias != null && !estado.permite(STOCK) ||
                    alcanceKardexCambio)
                estado.dashboard = null;
            if (!estado.permite("REPORTES.CONSULTAR_STOCK") || !estado.permite(STOCK)) estado.reporteStock = null;
            if (!estado.permite("REPORTES.CONSULTAR_MOVIMIENTOS")) estado.reporteMovimientos = null;
            if (!estado.permite(CATALOGO) && (estado.pantalla == Pantalla.CATALOGO || estado.pantalla == Pantalla.PRODUCTO ||
                    estado.pantalla == Pantalla.MOVIMIENTO || estado.pantalla == Pantalla.RESULTADO ||
                    estado.pantalla == Pantalla.KARDEX || estado.pantalla == Pantalla.NUEVO ||
                    estado.pantalla == Pantalla.GESTION_CATALOGO || estado.pantalla == Pantalla.IMAGENES)) {
                estado.pantalla = Pantalla.DESTINO;
                estado.error = "PERMISO_INSUFICIENTE";
            }
            if (!estado.permite("IMAGEN.CONSULTAR")) { estado.imagenes = null; estado.imagenVisible = null; }
            if (!estado.permite("IMAGEN.CARGAR")) estado.cargaImagen = null;
        }
        emitir();
    }

    private Runnable resolverAcceso() throws IOException, InventarioRepository.Fallo, InterruptedException {
        Acceso acceso = repository.validar();
        var copia = repository.copia(acceso);
        boolean retomar = "SIN_VINCULAR".equals(acceso.estado) && "REGISTRO_HABILITADO".equals(repository.estadoInicial());
        boolean altaTrabajador = "SIN_VINCULAR".equals(acceso.estado) && acceso.configuracionInicialCompleta;
        List<Rol> roles = acceso.esPropietarioInicial && !acceso.configuracionInicialCompleta
                ? repository.roles() : Collections.emptyList();
        return () -> {
            estado.enLinea = true;
            estado.acceso = acceso;
            estado.copia = copia;
            estado.roles = roles;
            estado.inicio = retomar ? "REGISTRO_HABILITADO" : altaTrabajador ? "PROPIETARIO_REGISTRADO" : null;
            if (acceso.activo()) entrarPanel();
            else if (acceso.esPropietarioInicial && !roles.isEmpty()) estado.pantalla = Pantalla.ROLES;
            else if (retomar || altaTrabajador) {
                estado.registroTrabajador = altaTrabajador;
                prepararRegistro(true);
                revisarVerificacion();
            } else estado.pantalla = Pantalla.ESTADO;
        };
    }

    private void falloAcceso(String error) {
        estado.error = error;
        if ("SIN_CONEXION".equals(error)) estado.enLinea = false;
        if (repository.uid() == null) {
            estado.pantalla = Pantalla.ACCESO;
            return;
        }
        estado.pantalla = Pantalla.ESTADO;
        if (!"SIN_CONEXION".equals(error)) return;
        executor.execute(() -> {
            var copia = repository.copia(null);
            main.post(() -> {
                if (copia.acceso != null && estado.pantalla == Pantalla.ESTADO && !estado.ocupado) {
                    estado.acceso = copia.acceso;
                    estado.copia = copia;
                    entrarPanel();
                }
            });
        });
    }

    private interface Operacion { Runnable hacer() throws IOException, InventarioRepository.Fallo, InterruptedException; }
    private interface Error { void mostrar(String error); }
    private void ejecutar(Operacion operacion, Error error) {
        if (estado.ocupado) return;
        estado.ocupado = true;
        estado.error = null;
        emitir();
        executor.execute(() -> {
            Runnable fin;
            try {
                fin = operacion.hacer();
            } catch (IOException e) {
                fin = () -> error.mostrar("SIN_CONEXION");
            } catch (InventarioRepository.Fallo e) {
                fin = () -> {
                    if (e.bloqueaCuenta() && estado.acceso != null && estado.acceso.activo()) {
                        estado.acceso = null;
                        estado.copia = null;
                        estado.pantalla = Pantalla.ESTADO;
                        estado.error = "VALIDAR";
                    } else error.mostrar(e.codigo == null ? "ERROR" : e.codigo);
                };
            } catch (SQLiteException e) {
                Log.w("NJH", "No se pudo guardar en SQLite", e);
                fin = () -> error.mostrar("ERROR_LOCAL");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                Log.w("NJH", "No se pudo completar la operación", e);
                fin = () -> error.mostrar("ERROR");
            }
            Runnable resultado = fin;
            main.post(() -> {
                estado.ocupado = false;
                resultado.run();
                emitir();
            });
        });
    }

    void emitir() { cambios.setValue(estado); }

    @Override protected void onCleared() {
        borrarClaveParaTema();
        executor.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }
}

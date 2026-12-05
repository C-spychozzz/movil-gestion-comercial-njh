package com.example.gestion_comercial_njh.data;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

public final class Contrato {
    public static final class SolicitudReportePdf {
        public final String idSolicitud, tipoReporte, desde, hasta;
        public final Long idProducto;

        public SolicitudReportePdf(String idSolicitud, String tipoReporte, Long idProducto, String desde, String hasta) {
            this.idSolicitud = idSolicitud;
            this.tipoReporte = tipoReporte;
            this.idProducto = idProducto;
            this.desde = desde;
            this.hasta = hasta;
        }

        public boolean coincide(String tipo, Long producto, String inicio, String fin) {
            return tipoReporte.equals(tipo) && java.util.Objects.equals(idProducto, producto)
                    && java.util.Objects.equals(desde, inicio) && java.util.Objects.equals(hasta, fin);
        }
    }

    public static final class ReportePdf {
        public long idReportePdf;
    }

    public static final class EnlacePdf {
        public String url;
    }

    public static final class MetodoPago {
        public int idMetodoPago;
        public String nombre;
    }

    public static final class LineaVenta {
        public final long idProducto;
        public final int cantidad;

        public LineaVenta(long idProducto, int cantidad) {
            this.idProducto = idProducto;
            this.cantidad = cantidad;
        }
    }

    public static final class NuevaVenta {
        public final String claveIdempotencia;
        public final int idMetodoPago;
        public final List<LineaVenta> lineas;

        public NuevaVenta(String claveIdempotencia, int idMetodoPago, List<LineaVenta> lineas) {
            this.claveIdempotencia = claveIdempotencia;
            this.idMetodoPago = idMetodoPago;
            this.lineas = lineas;
        }
    }

    public static final class Venta {
        public int idVenta;
        public java.math.BigDecimal total;
        public String estadoVenta;
        public boolean boletaBetaDisponible;
        public List<DetalleVenta> lineas = Collections.emptyList();
    }

    public static final class DetalleVenta {
        public String nombreProducto;
        public int cantidad;
        public java.math.BigDecimal precioUnitarioVenta, subtotal;
    }

    public static final class BoletaBeta {
        public long idBoletaVenta;
        public String estadoComprobante;
        public String codigoRespuestaSunat;
    }
    private Contrato() {}

    public static final String CATALOGO = "CATALOGO.CONSULTAR";
    public static final String STOCK = "INVENTARIO.CONSULTAR_STOCK";
    public static final String PROPIO = "KARDEX.CONSULTAR_PROPIO";
    public static final String TODOS = "KARDEX.CONSULTAR_TODOS";
    public static final String NEGOCIO = "NEGOCIO.CONSULTAR";
    public static final String PREFERENCIAS = "PREFERENCIAS.EDITAR_LOCALES";
    public static final String NUEVA_CATEGORIA = "CATEGORIA.CREAR";
    public static final String NUEVO_PRODUCTO = "PRODUCTO.CREAR";

    public static class EstadoInicial { public String estado; }
    public static class Vinculo {
        public final String nombres, apellidos;
        public Vinculo(String nombres, String apellidos) {
            this.nombres = nombres;
            this.apellidos = apellidos;
        }
    }
    public static class Acceso {
        public String uid, estado, validadoEnUtc, accesoLocalHastaUtc;
        public boolean esPropietarioInicial, configuracionInicialCompleta;
        public List<String> roles = Collections.emptyList();
        public List<String> permisos = Collections.emptyList();
        public List<Opcion> opcionesMenu = Collections.emptyList();

        public boolean permite(String permiso) { return permisos.contains(permiso); }
        public boolean activo() { return "ACTIVO".equals(estado) && configuracionInicialCompleta; }
    }
    public static class Opcion {
        public String codigo;
        public int orden;
        public boolean requiereConexion;
    }
    public static class Rol {
        public String codigo;
        public List<String> permisos;
        public Rol(String codigo, List<String> permisos) { this.codigo = codigo; this.permisos = permisos; }
    }
    public static class RolesEditables {
        public List<Rol> roles;
        public List<String> permisos;
    }
    public static class Configuracion {
        public final String nombreComercial, direccionFisica, celular;
        public final BigDecimal latitud, longitud;
        public final List<Rol> roles;
        public Configuracion(String nombre, String direccion, BigDecimal latitud, BigDecimal longitud, List<Rol> roles, String celular) {
            this.nombreComercial = nombre;
            this.direccionFisica = direccion;
            this.latitud = latitud;
            this.longitud = longitud;
            this.roles = roles;
            this.celular = celular;
        }
    }
    public static class Categoria {
        public int idCategoria;
        public String nombre;
        public boolean estaActiva;
        public Categoria(String nombre) { this.nombre = nombre; }
    }
    public static class Producto {
        public long idProducto;
        public int stockMinimo;
        public String nombre, sku;
        public BigDecimal precioVenta;
        public boolean activo;
        public Categoria categoria;
        public Integer stockConfirmado;
        public Long revisionStock;
        public Long idImagenPrincipal;
    }
    public static class AltaProducto {
        public final int idCategoria, stockMinimo;
        public final String sku, nombre;
        public final BigDecimal precioVenta;
        public List<ValorAtributo> atributos = Collections.emptyList();
        public AltaProducto(int categoria, String sku, String nombre, BigDecimal precio, int minimo) {
            this.idCategoria = categoria;
            this.sku = sku;
            this.nombre = nombre;
            this.precioVenta = precio;
            this.stockMinimo = minimo;
        }
    }
    public static class ValorAtributo {
        public int idAtributo;
        public String nombre, valor;
        public ValorAtributo(int idAtributo, String valor) { this.idAtributo = idAtributo; this.valor = valor; }
    }
    public static class Atributo {
        public int idAtributo, idCategoria;
        public String nombre, tipoDato;
        public boolean esObligatorio;
        public Atributo(String nombre, String tipoDato) { this.nombre = nombre; this.tipoDato = tipoDato; }
    }
    public static class GestionCatalogo {
        public List<Categoria> categorias;
        public List<Atributo> atributos, vinculados;
        public List<Producto> inactivos;
    }
    public static class Detalle {
        public long idProducto;
        public int idCategoria, stockMinimo;
        public String sku, nombre;
        public BigDecimal precioVenta;
        public boolean activo;
        public List<ValorAtributo> atributos;
    }
    public static class Imagen {
        public long idImagen;
        public String url;
    }
    public static class Catalogo {
        public String obtenidoEnUtc;
        public List<Producto> productos;
    }
    public static class Negocio {
        public String nombreComercial, direccionFisica, celular;
        public BigDecimal latitud, longitud;
    }
    public static class Problema { public String codigo, title; }
    public static class Movimiento {
        public String idOperacionMovil, codigoConcepto, motivo;
        public long idProducto;
        public int cantidad;
        public Long revisionStockEsperada, idMovimientoReferencia;
    }
    public static class Confirmacion {
        public long idMovimiento;
        public Integer stockConfirmado;
        public Long revisionStock;
        public String confirmadoEnUtc;
    }
    public static class Intento {
        public Movimiento movimiento;
        public boolean automatico;
        public String estado, problema;
        public long idMovimiento;
    }
    public static class Historial {
        public Long siguiente;
        public List<Confirmado> movimientos = Collections.emptyList();
    }
    public static class Confirmado {
        public Long idDetalleVenta;
        public long idMovimiento;
        public String codigoConcepto, confirmadoEnUtc, motivo, producto, sku;
        public int cantidad;
        public Long idMovimientoReferencia;
    }
    public static class Trabajador {
        public int idUsuario;
        public String nombreVisible, estado, rol;
    }
    public static class CambioTrabajador {
        public final String accion, rol;
        public CambioTrabajador(String accion, String rol) { this.accion = accion; this.rol = rol; }
    }
    public static class Existencias {
        public int productosActivos, agotados, stockBajo;
        public long unidades;
    }
    public static class Dashboard {
        public String zonaHoraria;
        public java.math.BigDecimal totalVentasRegistradas;
        public Existencias existencias;
        public boolean consultaMovimientos, consultaValorVentas;
        public List<Confirmado> movimientos;
        public List<ActividadDiaria> actividad;
        public List<VentaDiaria> ventasDiarias;
    }
    public static class VentaDiaria {
        public String dia;
        public BigDecimal total;
        public int cantidad;
    }
    public static class ActividadDiaria {
        public String dia;
        public long entradas, ventas;
        public BigDecimal valorEstimado;
    }
    public static class FilaStock {
        public String nombre, sku, categoria;
        public int stockConfirmado, stockMinimo;
    }
    public static class EstadoStock {
        public Long siguiente;
        public List<FilaStock> productos;
    }
    public static class Evento {
        public long idEvento;
        public String accion, recurso, idRecurso, fechaHoraUtc, autor;
    }
    public static class Eventos {
        public Long siguiente;
        public List<Evento> eventos;
    }

    public enum Concepto {
        ENTRADA_INICIAL("INVENTARIO.REGISTRAR_ENTRADA_INICIAL", false, false),
        ENTRADA_ABASTECIMIENTO("INVENTARIO.REGISTRAR_ABASTECIMIENTO", true, false),
        SALIDA_ALMACEN("INVENTARIO.REGISTRAR_SALIDA_ALMACEN", true, false),
        SALIDA_VENTA("VENTAS.REGISTRAR_SALIDA", true, false),
        AJUSTE_POSITIVO("INVENTARIO.REGISTRAR_AJUSTE", false, true),
        AJUSTE_NEGATIVO("INVENTARIO.REGISTRAR_AJUSTE", false, true);

        public final String permiso;
        public final boolean automatico, ajuste;
        Concepto(String permiso, boolean automatico, boolean ajuste) {
            this.permiso = permiso;
            this.automatico = automatico;
            this.ajuste = ajuste;
        }
    }
}

package com.example.gestion_comercial_njh;

import android.widget.ArrayAdapter;

import com.example.gestion_comercial_njh.data.Contrato.MetodoPago;
import com.example.gestion_comercial_njh.data.Contrato.Producto;
import com.example.gestion_comercial_njh.databinding.RowSaleLineBinding;
import com.example.gestion_comercial_njh.databinding.ScreenSalesBinding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.example.gestion_comercial_njh.MainActivity.aviso;
import static com.example.gestion_comercial_njh.MainActivity.error;
import static com.example.gestion_comercial_njh.MainActivity.visible;

final class VistasVentas {
    private final MainActivity vista;
    private final InventarioViewModel vm;
    private List<Producto> productos = Collections.emptyList();
    private List<MetodoPago> metodos;
    private Object copia;
    private long producto;

    VistasVentas(MainActivity vista, InventarioViewModel vm) {
        this.vista = vista;
        this.vm = vm;
    }

    void mostrar() {
        copia = null;
        productos = Collections.emptyList();
        metodos = null;
        producto = 0;
        var inflater = vista.getLayoutInflater();
        var b = ScreenSalesBinding.inflate(inflater);
        var productoValidado = new VistasAcceso.CampoValidado(b.productField, b.product,
                v -> producto == 0 ? R.string.sale_choose_product : 0);
        var cantidadValidada = new VistasAcceso.CampoValidado(b.quantityField, b.quantity,
                v -> validarCantidad(v));
        var pagoValidado = new VistasAcceso.CampoValidado(b.paymentField, b.payment,
                v -> vm.estado().metodoPago == 0 ? R.string.sale_choose_payment : 0);
        b.product.setOnItemClickListener((parent, item, pos, id) -> {
            producto = productos.get(pos).idProducto;
            productoValidado.limpiarError();
            cantidadValidada.limpiarError();
        });
        b.payment.setOnItemClickListener((parent, item, pos, id) -> {
            vm.estado().metodoPago = metodos.get(pos).idMetodoPago;
            pagoValidado.limpiarError();
        });
        b.add.setOnClickListener(v -> {
            boolean valido = productoValidado.validar() & cantidadValidada.validar();
            if (valido) vm.lineaVenta(producto, cantidad(cantidadValidada.valor()));
        });
        b.reload.setOnClickListener(v -> { vm.cargarMetodosPago(); vm.refrescar(); });
        b.betaPdf.setOnClickListener(v -> vm.boletaBeta(false, vista::abrirPdf));
        b.betaSend.setOnClickListener(v -> vm.boletaBeta(true, vista::abrirPdf));
        b.submit.setOnClickListener(v -> {
            var e = vm.estado();
            if (e.ventaConfirmada != null) vm.nuevaVenta();
            else if (e.ventaPendiente != null) vm.registrarVenta();
            else if (e.lineasVenta.isEmpty()) aviso(b.status, R.string.sale_need_lines);
            else if (pagoValidado.validar()) vm.registrarVenta();
        });
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            if (copia != e.copia) {
                copia = e.copia;
                productos = new ArrayList<>();
                var etiquetas = new ArrayList<String>();
                boolean conservaProducto = false;
                if (e.copia != null) for (Producto p : e.copia.productos) {
                    if (p.stockConfirmado == null || p.stockConfirmado <= 0) continue;
                    productos.add(p);
                    etiquetas.add(vista.getString(R.string.sale_product_label, p.nombre, p.sku));
                    conservaProducto |= p.idProducto == producto;
                }
                b.product.setAdapter(new ArrayAdapter<>(vista, android.R.layout.simple_list_item_1, etiquetas));
                if (!conservaProducto && producto != 0) {
                    producto = 0;
                    b.product.setText("", false);
                    productoValidado.limpiarError();
                }
            }
            if (metodos != e.metodosPago) {
                metodos = e.metodosPago;
                var etiquetas = new ArrayList<String>();
                String seleccionado = "";
                if (metodos != null) for (MetodoPago pago : metodos) {
                    etiquetas.add(pago.nombre);
                    if (pago.idMetodoPago == e.metodoPago) seleccionado = pago.nombre;
                }
                if (seleccionado.isEmpty()) e.metodoPago = 0;
                b.payment.setAdapter(new ArrayAdapter<>(vista, android.R.layout.simple_list_item_1, etiquetas));
                b.payment.setText(seleccionado, false);
                pagoValidado.limpiarError();
            }
            boolean pendiente = e.ventaPendiente != null;
            boolean confirmada = e.ventaConfirmada != null;
            boolean carga = e.ocupado || e.cargaCatalogo;
            boolean editable = !carga && !pendiente && !confirmada && e.enLinea;
            visible(b.form, !pendiente && !confirmada);
            visible(b.receipt, confirmada);
            boolean beta = confirmada && e.ventaConfirmada.boletaBetaDisponible;
            String estadoBeta = e.boletaBeta == null ? "" : e.boletaBeta.estadoComprobante;
            boolean conciliando = "CONFIRMACION_PENDIENTE".equals(estadoBeta);
            boolean aceptada = "ACEPTADO".equals(estadoBeta);
            boolean rechazada = "RECHAZADO".equals(estadoBeta);
            aviso(b.betaStatus, !beta ? 0 : conciliando ? R.string.sale_beta_pending :
                    aceptada ? R.string.sale_beta_accepted : rechazada ? R.string.sale_beta_rejected : R.string.sale_beta_notice);
            visible(b.betaPdf, beta);
            visible(b.betaSend, beta && !aceptada && !rechazada);
            b.betaPdf.setEnabled(!carga && e.enLinea);
            b.betaSend.setEnabled(!carga && e.enLinea);
            b.betaSend.setText(conciliando ? R.string.sale_beta_check : R.string.sale_beta_send);
            if (confirmada) {
                b.receipt.setText(vista.getString(R.string.sale_confirmed, e.ventaConfirmada.idVenta,
                        e.ventaConfirmada.total.toPlainString()));
                if (b.payment.length() != 0) {
                    b.payment.setText("", false);
                    pagoValidado.limpiarError();
                }
            }
            b.lines.removeAllViews();
            if (!confirmada && !pendiente) {
                if (e.lineasVenta.isEmpty()) {
                    var fila = RowSaleLineBinding.inflate(inflater, b.lines, false);
                    fila.summary.setText(R.string.sale_empty);
                    visible(fila.remove, false);
                    b.lines.addView(fila.getRoot());
                }
                e.lineasVenta.forEach((id, cantidad) -> {
                    var fila = RowSaleLineBinding.inflate(inflater, b.lines, false);
                    String nombre = vista.getString(R.string.sale_product_id, id);
                    if (e.copia != null) for (Producto p : e.copia.productos) {
                        if (p.idProducto == id) { nombre = p.nombre; break; }
                    }
                    fila.summary.setText(vista.getString(R.string.sale_line_summary, nombre, cantidad));
                    fila.remove.setContentDescription(vista.getString(R.string.sale_remove_named, nombre));
                    fila.remove.setEnabled(editable);
                    fila.remove.setOnClickListener(v -> vm.lineaVenta(id, 0));
                    b.lines.addView(fila.getRoot());
                });
            }
            b.productField.setEnabled(editable && !productos.isEmpty());
            b.quantityField.setEnabled(editable);
            b.paymentField.setEnabled(editable && metodos != null && !metodos.isEmpty());
            b.add.setEnabled(editable && !productos.isEmpty());
            b.submit.setEnabled(!carga && (confirmada || e.enLinea && (pendiente || metodos != null && !metodos.isEmpty())));
            b.submit.setText(confirmada ? R.string.sale_new : pendiente ? R.string.retry_online : R.string.sale_register);
            visible(b.reload, !carga && !pendiente && !confirmada &&
                    (!e.enLinea || metodos == null || e.errorCatalogo));
            aviso(b.status, carga ? R.string.checking : pendiente ? R.string.sale_pending_retry :
                    !e.enLinea && !confirmada ? R.string.online_required : e.error != null ? error(e.error) :
                    !confirmada && metodos != null && productos.isEmpty() ? R.string.sale_no_products : 0);
        }, () -> vm.entrarPanel());
    }

    private static int cantidad(String texto) {
        if (!texto.matches("[1-9][0-9]{0,9}")) return 0;
        try { return Math.max(0, Integer.parseInt(texto)); }
        catch (NumberFormatException e) { return 0; }
    }

    private int validarCantidad(String texto) {
        int unidades = cantidad(texto);
        if (unidades == 0) return R.string.sale_positive_quantity;
        for (Producto disponible : productos) {
            if (disponible.idProducto == producto && unidades > disponible.stockConfirmado)
                return R.string.stock_insufficient;
        }
        return 0;
    }
}

package com.example.gestion_comercial_njh;

import android.widget.ArrayAdapter;
import androidx.appcompat.widget.PopupMenu;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.example.gestion_comercial_njh.data.Contrato.MetodoPago;
import com.example.gestion_comercial_njh.data.Contrato.Producto;
import com.example.gestion_comercial_njh.data.Contrato.Venta;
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
        var etiquetasProducto = new ArrayList<String>();
        var filasVisibles = new java.util.LinkedHashMap<Long, String>();
        boolean[] filasEditables = {false};
        var productoValidado = new VistasAcceso.CampoValidado(b.productField, b.product,
                v -> producto == 0 ? R.string.sale_choose_product : 0);
        var cantidadValidada = new VistasAcceso.CampoValidado(b.quantityField, b.quantity,
                v -> validarCantidad(v));
        CampoNumerico.unidades(b.quantity, R.string.sale_quantity, 1);
        b.paymentOptions.setOnCheckedStateChangeListener((grupo, ids) -> {
            vm.estado().metodoPago = ids.isEmpty() ? 0 : (Integer) grupo.findViewById(ids.get(0)).getTag();
            aviso(b.paymentError, 0);
        });
        b.product.setOnItemClickListener((parent, item, pos, id) -> {
            producto = productos.get(pos).idProducto;
            productoValidado.limpiarError();
            cantidadValidada.limpiarError();
        });
        b.add.setOnClickListener(v -> {
            boolean valido = productoValidado.validar() & cantidadValidada.validar();
            if (valido) {
                vista.ocultarTeclado();
                vm.lineaVenta(producto, cantidad(cantidadValidada.valor()));
            }
        });
        b.openInventory.setOnClickListener(v -> vm.destino("INVENTARIO"));
        b.saleActions.setOnClickListener(v -> {
            var menu = new PopupMenu(vista, v);
            menu.getMenu().add(R.string.sale_show_detail).setOnMenuItemClickListener(item -> {
                vm.detalleVenta(this::mostrarDetalle);
                return true;
            });
            menu.show();
        });
        b.betaPdf.setOnClickListener(v -> vm.boletaBeta(false, vista::abrirPdf));
        b.betaSend.setOnClickListener(v -> vm.boletaBeta(true, vista::abrirPdf));
        b.submit.setOnClickListener(v -> {
            var e = vm.estado();
            if (e.ventaConfirmada != null) vm.nuevaVenta();
            else if (e.lineasVenta.isEmpty()) aviso(b.status, R.string.sale_need_lines);
            else if (e.metodoPago == 0) aviso(b.paymentError, R.string.sale_choose_payment);
            else {
                vista.ocultarTeclado();
                vm.registrarVenta();
            }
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
                if (!etiquetas.equals(etiquetasProducto)) {
                    b.product.setAdapter(new ArrayAdapter<>(vista, android.R.layout.simple_list_item_1, etiquetas));
                    etiquetasProducto.clear();
                    etiquetasProducto.addAll(etiquetas);
                }
                if (!conservaProducto && producto != 0) {
                    producto = 0;
                    b.product.setText("", false);
                    productoValidado.limpiarError();
                }
            }
            if (metodos != e.metodosPago) {
                metodos = e.metodosPago;
                int seleccionado = e.metodoPago;
                b.paymentOptions.removeAllViews();
                if (metodos != null) for (MetodoPago pago : metodos) {
                    var opcion = new Chip(vista);
                    opcion.setId(android.view.View.generateViewId());
                    opcion.setTag(pago.idMetodoPago);
                    opcion.setText(pago.nombre);
                    opcion.setCheckable(true);
                    opcion.setEnsureMinTouchTargetSize(true);
                    int icono = iconoPago(pago.idMetodoPago);
                    if (icono != 0) {
                        opcion.setChipIconResource(icono);
                        opcion.setChipIconVisible(true);
                    }
                    b.paymentOptions.addView(opcion);
                    if (pago.idMetodoPago == seleccionado) b.paymentOptions.check(opcion.getId());
                }
                if (b.paymentOptions.getCheckedChipId() == android.view.View.NO_ID) e.metodoPago = 0;
            }
            boolean pendiente = e.ventaPendiente != null;
            boolean confirmada = e.ventaConfirmada != null;
            boolean carga = e.ocupado || e.cargaCatalogo;
            boolean editable = !carga && !pendiente && !confirmada && e.enLinea;
            visible(b.form, !pendiente && !confirmada);
            visible(b.receiptRow, confirmada);
            b.saleActions.setEnabled(!e.ocupado);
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
                b.paymentOptions.clearCheck();
            }
            var filas = new java.util.LinkedHashMap<Long, String>();
            if (!confirmada && !pendiente) e.lineasVenta.forEach((id, cantidad) -> {
                String nombre = vista.getString(R.string.sale_product_id, id);
                if (e.copia != null) for (Producto p : e.copia.productos) {
                    if (p.idProducto == id) { nombre = p.nombre; break; }
                }
                filas.put(id, nombre);
            });
            if (!filas.equals(filasVisibles) || filasEditables[0] != editable ||
                    !java.util.Objects.equals(b.lines.getTag(), e.lineasVenta)) {
                filasVisibles.clear();
                filasVisibles.putAll(filas);
                filasEditables[0] = editable;
                b.lines.setTag(new java.util.LinkedHashMap<>(e.lineasVenta));
                b.lines.removeAllViews();
                filas.forEach((id, nombre) -> {
                    var fila = RowSaleLineBinding.inflate(inflater, b.lines, false);
                    fila.summary.setText(vista.getString(R.string.sale_line_summary, nombre, e.lineasVenta.get(id)));
                    fila.remove.setContentDescription(vista.getString(R.string.sale_remove_named, nombre));
                    fila.remove.setEnabled(editable);
                    fila.remove.setOnClickListener(v -> vm.lineaVenta(id, 0));
                    b.lines.addView(fila.getRoot());
                });
            }
            b.productField.setEnabled(editable && !productos.isEmpty());
            b.quantityField.setEnabled(editable);
            for (int i = 0; i < b.paymentOptions.getChildCount(); i++)
                b.paymentOptions.getChildAt(i).setEnabled(editable);
            b.add.setEnabled(editable && !productos.isEmpty());
            visible(b.submit, !pendiente);
            b.submit.setEnabled(!carga && (confirmada || e.enLinea && metodos != null && !metodos.isEmpty()));
            b.submit.setText(confirmada ? R.string.sale_new : R.string.sale_register);
            boolean sinStock = editable && productos.isEmpty() && !e.errorCatalogo;
            visible(b.openInventory, sinStock && e.acceso != null &&
                    e.acceso.opcionesMenu.stream().anyMatch(o -> "INVENTARIO".equals(o.codigo)));
            aviso(b.status, pendiente ? R.string.sale_checking_confirmation : carga ? R.string.checking :
                    !e.enLinea && !confirmada ? R.string.online_required : e.error != null ? error(e.error) :
                    e.errorCatalogo && !confirmada ? R.string.request_failed : sinStock ? R.string.sale_no_products : 0);
        }, () -> vm.entrarPanel());
    }

    private static int iconoPago(int id) {
        switch (id) {
            case 1: return R.drawable.njh_pay_cash;
            case 2: return R.drawable.njh_pay_card;
            case 3: return R.drawable.njh_pay_transfer;
            default: return 0;
        }
    }

    private void mostrarDetalle(Venta venta) {
        if (vista.isFinishing() || vista.isDestroyed()) return;
        var filas = new ArrayList<String>();
        if (venta.lineas != null) for (var linea : venta.lineas)
            filas.add(vista.getString(R.string.sale_detail_line, linea.nombreProducto, linea.cantidad,
                    linea.precioUnitarioVenta.toPlainString(), linea.subtotal.toPlainString()));
        filas.add(vista.getString(R.string.sale_confirmed, venta.idVenta, venta.total.toPlainString()));
        new MaterialAlertDialogBuilder(vista).setTitle(R.string.sale_lines)
                .setItems(filas.toArray(new String[0]), null)
                .setPositiveButton(android.R.string.ok, null).show();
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

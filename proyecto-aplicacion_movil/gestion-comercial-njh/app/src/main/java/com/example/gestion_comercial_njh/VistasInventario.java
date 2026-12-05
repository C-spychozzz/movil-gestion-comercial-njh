package com.example.gestion_comercial_njh;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.gestion_comercial_njh.databinding.*;
import com.example.gestion_comercial_njh.data.InventarioRepository;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.math.BigDecimal;
import java.text.Collator;
import java.text.DateFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import static com.example.gestion_comercial_njh.InventarioViewModel.Pantalla;
import static com.example.gestion_comercial_njh.MainActivity.*;
import static com.example.gestion_comercial_njh.VistasAcceso.*;
import static com.example.gestion_comercial_njh.data.Contrato.*;

final class VistasInventario {
    private final MainActivity vista;
    private final InventarioViewModel vm;
    private final Preferencias preferencias;
    private final LayoutInflater inflater;
    private final FotosProducto fotos;

    VistasInventario(MainActivity vista, Preferencias preferencias) {
        this.vista = vista;
        this.preferencias = preferencias;
        vm = vista.vm;
        inflater = vista.getLayoutInflater();
        fotos = new FotosProducto(vista);
    }

    void cerrar() { fotos.cerrar(); }

    void catalogo() {
        var b = ScreenCatalogBinding.inflate(inflater);
        var adaptador = new Productos();
        b.products.setAdapter(adaptador);
        b.search.setText(vm.estado().consulta);
        b.search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                vm.estado().consulta = s.toString();
                actualizarCatalogo(b, adaptador);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        b.category.setOnClickListener(v -> filtrarCategoria());
        b.order.setOnClickListener(v -> {
            var e = vm.estado();
            e.descendente = !e.descendente;
            preferencias.orden(e.descendente);
            vm.emitir();
        });
        b.retry.setOnClickListener(v -> vm.refrescar());
        b.clear.setOnClickListener(v -> {
            vm.estado().categoria = 0;
            b.search.setText("");
            actualizarCatalogo(b, adaptador);
        });
        b.createProduct.setOnClickListener(v -> vm.nuevo());
        vista.mostrar(b.getRoot(), () -> actualizarCatalogo(b, adaptador), () -> {});
    }

    private void actualizarCatalogo(ScreenCatalogBinding b, Productos adaptador) {
        var e = vm.estado();
        var lista = new ArrayList<Producto>();
        var consulta = e.consulta.trim().toLowerCase(Locale.ROOT);
        var categorias = categoriasCopia();
        b.category.setText(e.categoria == 0 || !categorias.containsKey(e.categoria)
                ? vista.getText(R.string.category) : categorias.get(e.categoria));
        b.order.setText(e.descendente ? R.string.order_desc : R.string.order_asc);
        if (e.copia != null) {
            for (Producto p : e.copia.productos) {
                if (e.categoria != 0 && e.categoria != p.categoria.idCategoria) continue;
                if (p.nombre.toLowerCase(Locale.ROOT).contains(consulta) || p.sku.toLowerCase(Locale.ROOT).contains(consulta))
                    lista.add(p);
            }
        }
        Collator comparador = Collator.getInstance();
        Comparator<Producto> orden = (a, d) -> comparador.compare(a.nombre, d.nombre);
        lista.sort((e.descendente ? orden.reversed() : orden).thenComparingLong(p -> p.idProducto));
        boolean mostrarStock = e.permite(STOCK);
        String cuentaFotos = e.enLinea && e.permite("IMAGEN.CONSULTAR") ? e.acceso.uid : null;
        var tarjetas = new ArrayList<Tarjeta>(lista.size());
        for (Producto p : lista) {
            tarjetas.add(new Tarjeta(p, sku(p), mostrarStock ? stock(p) : null, cuentaFotos));
        }
        adaptador.submitList(tarjetas);
        boolean existeCopia = e.copia != null && e.copia.obtenida != null;
        boolean filtrado = !consulta.isEmpty() || e.categoria != 0;
        if (e.error != null) aviso(b.status, error(e.error));
        else if (!e.enLinea) aviso(b.status, R.string.offline);
        else if (e.errorCatalogo) aviso(b.status, R.string.catalog_error);
        else if (e.cargaCatalogo && !existeCopia) aviso(b.status, R.string.loading_catalog);
        else aviso(b.status, existeCopia && lista.isEmpty() ?
                filtrado ? R.string.empty_results : R.string.empty_catalog : 0);
        visible(b.copy, existeCopia && (!e.enLinea || e.errorCatalogo));
        if (existeCopia) b.copy.setText(vista.getString(R.string.local_copy, fecha(e.copia.obtenida)));
        visible(b.progress, e.cargaCatalogo);
        visible(b.retry, !e.cargaCatalogo && (!e.enLinea || e.errorCatalogo));
        visible(b.clear, filtrado && lista.isEmpty());
        boolean inventario = "INVENTARIO".equals(e.destino) && e.enLinea;
        visible(b.createProduct, inventario && e.permite(NUEVO_PRODUCTO));
        b.createProduct.setEnabled(!e.ocupado);
    }

    private LinkedHashMap<Integer, String> categoriasCopia() {
        var categorias = new LinkedHashMap<Integer, String>();
        if (vm.estado().copia != null)
            for (Producto p : vm.estado().copia.productos) categorias.putIfAbsent(p.categoria.idCategoria, p.categoria.nombre);
        return categorias;
    }

    private void filtrarCategoria() {
        var e = vm.estado();
        if (e.enLinea && !e.ocupado && "INVENTARIO".equals(e.destino)) {
            vm.listarCategorias(this::mostrarFiltroCategoria);
        } else {
            mostrarFiltroCategoria(java.util.Collections.emptyList());
        }
    }

    private void mostrarFiltroCategoria(List<Categoria> disponibles) {
        var e = vm.estado();
        if (e.pantalla != Pantalla.CATALOGO || vista.isFinishing() || vista.isDestroyed()) return;
        vista.ocultarTeclado();
        var categorias = categoriasCopia();
        for (Categoria categoria : disponibles) categorias.putIfAbsent(categoria.idCategoria, categoria.nombre);
        var ids = new ArrayList<>(categorias.keySet());
        ids.add(0, 0);
        var nombres = new ArrayList<>(categorias.values());
        nombres.add(0, vista.getString(R.string.all_categories));
        var titulo = com.example.gestion_comercial_njh.databinding.DialogCategoryTitleBinding.inflate(inflater);
        boolean gestion = e.enLinea && !e.ocupado && "INVENTARIO".equals(e.destino);
        var dialogo = new MaterialAlertDialogBuilder(vista).setCustomTitle(titulo.getRoot())
                .setSingleChoiceItems(nombres.toArray(new String[0]), ids.indexOf(vm.estado().categoria), (d, i) -> {
                    vm.estado().categoria = ids.get(i);
                    vm.emitir();
                    d.dismiss();
                }).setNeutralButton(R.string.cancel, null);
        if (gestion && VistasGestion.puedeGestionar(e))
            dialogo.setPositiveButton(R.string.manage_catalog, (d, i) -> vm.gestionCatalogo());
        var abierto = dialogo.create();
        visible(titulo.createCategory, gestion && e.permite(NUEVA_CATEGORIA));
        titulo.createCategory.setTooltipText(vista.getString(R.string.add_category));
        titulo.createCategory.setOnClickListener(v -> {
            abierto.dismiss();
            new VistasGestion(vista).editarCategoria(null);
        });
        abierto.show();
    }

    void nuevo() {
        var b = ScreenCreateProductBinding.inflate(inflater);
        obligatorio(b.categoryField);
        obligatorio(b.skuField);
        obligatorio(b.nameField);
        var editar = vm.estado().editar;
        var precioValidado = new VistasAcceso.CampoValidado(b.priceField, b.price,
                valor -> ValidacionCampos.precioReferencial(valor) || (editar != null &&
                        editar.precioVenta.toPlainString().equals(valor)) ? 0 : R.string.price_limit);
        CampoNumerico.flechas(b.price, R.string.price, BigDecimal.ZERO, new BigDecimal("9999.99"), BigDecimal.ONE);
        CampoNumerico.unidades(b.minimum, R.string.min_stock, 0);
        var categorias = vm.estado().categorias;
        var nombres = new ArrayList<String>();
        for (Categoria c : categorias) nombres.add(c.nombre);
        b.category.setAdapter(opciones(nombres));
        var definiciones = vm.estado().gestion.vinculados;
        var campos = new LinkedHashMap<Atributo, com.google.android.material.textfield.TextInputLayout>();
        var borradores = new LinkedHashMap<Integer, String>();
        if (editar != null) {
            b.sku.setText(editar.sku);
            b.name.setText(editar.nombre);
            b.price.setText(editar.precioVenta.toPlainString());
            b.minimum.setText(Integer.toString(editar.stockMinimo));
            for (ValorAtributo valor : editar.atributos) borradores.put(valor.idAtributo, valor.valor);
        }
        int[] elegida = {-1};
        java.util.function.IntConsumer seleccionar = posicion -> {
            for (var entrada : campos.entrySet())
                borradores.put(entrada.getKey().idAtributo, valorAtributo(entrada.getKey(), entrada.getValue()));
            elegida[0] = posicion;
            b.category.setText(nombres.get(posicion), false);
            campos.clear();
            b.attributes.removeAllViews();
            for (Atributo a : definiciones) {
                if (a.idCategoria != categorias.get(posicion).idCategoria) continue;
                var campo = campoAtributo(b.attributes, a, borradores.get(a.idAtributo));
                campos.put(a, campo);
                b.attributes.addView(campo);
            }
        };
        b.category.setOnItemClickListener((p, v, posicion, id) -> {
            vista.ocultarTeclado();
            seleccionar.accept(posicion);
        });
        if (editar != null) {
            for (int i = 0; i < categorias.size(); i++)
                if (categorias.get(i).idCategoria == editar.idCategoria) { seleccionar.accept(i); break; }
        }
        if (elegida[0] < 0 && categorias.size() == 1) seleccionar.accept(0);
        b.submit.setOnClickListener(v -> {
            if (!precioValidado.validar()) return;
            try {
                BigDecimal precio = decimalOpcional(b.price);
                String stock = texto(b.minimum);
                if (!stock.isEmpty() && !stock.matches("0|[1-9][0-9]{0,9}")) throw new IllegalArgumentException();
                int minimo = stock.isEmpty() ? 0 : Integer.parseInt(stock);
                if (elegida[0] < 0 || precio == null ||
                        !ValidacionCampos.sku(texto(b.sku)) || !ValidacionCampos.texto(texto(b.name), 150))
                    throw new IllegalArgumentException();
                var alta = new AltaProducto(categorias.get(elegida[0]).idCategoria, texto(b.sku), texto(b.name), precio, minimo);
                alta.atributos = new ArrayList<>();
                for (var entrada : campos.entrySet()) {
                    Atributo a = entrada.getKey();
                    var campo = entrada.getValue();
                    String valor = valorAtributo(a, campo);
                    if (valor.isEmpty() ? a.esObligatorio : !ValidacionCampos.atributo(valor, a.tipoDato)) {
                        campo.setError(vista.getString(R.string.invalid_attributes));
                        campo.getEditText().requestFocus();
                        return;
                    }
                    if (!valor.isEmpty()) alta.atributos.add(new ValorAtributo(a.idAtributo, valor));
                }
                vista.ocultarTeclado();
                vm.crearProducto(alta);
            } catch (IllegalArgumentException e) { aviso(b.status, R.string.invalid_input); }
        });
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            b.submit.setEnabled(!e.ocupado && !categorias.isEmpty() && e.enLinea &&
                    e.permite(editar == null ? NUEVO_PRODUCTO : "PRODUCTO.EDITAR"));
            aviso(b.status, e.ocupado ? R.string.saving : !e.enLinea ? R.string.validate_online :
                    categorias.isEmpty() ? R.string.no_category : error(e.error));
        }, () -> salir(texto(b.sku).length() + texto(b.name).length() + texto(b.price).length() > 0,
                editar == null ? Pantalla.CATALOGO : Pantalla.PRODUCTO));
    }

    private com.google.android.material.textfield.TextInputLayout campoAtributo(
            android.view.ViewGroup grupo, Atributo atributo, String valor) {
        com.google.android.material.textfield.TextInputLayout campo;
        if ("BOOLEANO".equals(atributo.tipoDato)) {
            var b = com.example.gestion_comercial_njh.databinding.FormBooleanAttributeBinding.inflate(inflater, grupo, false);
            var nombres = new ArrayList<String>();
            nombres.add(vista.getString(R.string.attribute_yes));
            nombres.add(vista.getString(R.string.attribute_no));
            if (!atributo.esObligatorio) nombres.add(vista.getString(R.string.attribute_no_value));
            b.name.setAdapter(opciones(nombres));
            b.name.setText("true".equals(valor) ? nombres.get(0) : "false".equals(valor) ? nombres.get(1) : "", false);
            b.name.setOnItemClickListener((p, v, posicion, id) -> b.getRoot().setError(null));
            campo = b.getRoot();
        } else {
            var b = FormCategoryBinding.inflate(inflater, grupo, false);
            campo = b.getRoot();
            b.name.setText(valor);
            switch (atributo.tipoDato) {
                case "ENTERO":
                    b.name.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
                    break;
                case "DECIMAL":
                    b.name.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED |
                            android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
                    break;
                case "FECHA":
                    b.name.setKeyListener(null);
                    b.name.setShowSoftInputOnFocus(false);
                    campo.setEndIconMode(com.google.android.material.textfield.TextInputLayout.END_ICON_CUSTOM);
                    campo.setEndIconDrawable(R.drawable.njh_calendar);
                    campo.setEndIconContentDescription(R.string.attribute_pick_date);
                    View.OnClickListener calendario = v -> elegirFechaAtributo(b, atributo.esObligatorio);
                    campo.setEndIconOnClickListener(calendario);
                    b.name.setOnClickListener(calendario);
                    break;
                default: break;
            }
        }
        campo.setHint(atributo.nombre);
        if (atributo.esObligatorio) obligatorio(campo);
        campo.getEditText().setSaveEnabled(false);
        return campo;
    }

    private String valorAtributo(Atributo atributo, com.google.android.material.textfield.TextInputLayout campo) {
        String valor = texto(campo.getEditText());
        if ("DECIMAL".equals(atributo.tipoDato)) return valor.replace(',', '.');
        if (!"BOOLEANO".equals(atributo.tipoDato)) return valor;
        if (vista.getString(R.string.attribute_yes).equals(valor)) return "true";
        return vista.getString(R.string.attribute_no).equals(valor) ? "false" : "";
    }

    private void elegirFechaAtributo(FormCategoryBinding campo, boolean requerido) {
        vista.ocultarTeclado();
        var fecha = java.time.LocalDate.now();
        try { fecha = java.time.LocalDate.parse(texto(campo.name)); }
        catch (java.time.format.DateTimeParseException ignored) {}
        var dialogo = new android.app.DatePickerDialog(vista, (selector, anio, mes, dia) -> {
            campo.name.setText(java.time.LocalDate.of(anio, mes + 1, dia).toString());
            campo.getRoot().setError(null);
        }, fecha.getYear(), fecha.getMonthValue() - 1, fecha.getDayOfMonth());
        if (!requerido) dialogo.setButton(android.content.DialogInterface.BUTTON_NEUTRAL,
                vista.getString(R.string.attribute_no_value), (d, cual) -> {
                    campo.name.setText("");
                    campo.getRoot().setError(null);
                });
        dialogo.show();
    }

    void producto() {
        var b = ScreenProductBinding.inflate(inflater);
        b.register.setOnClickListener(v -> vm.formulario(null));
        b.history.setOnClickListener(v -> vm.kardex());
        b.images.setOnClickListener(v -> vm.imagenes());
        b.edit.setOnClickListener(v -> vm.editarProducto());
        b.changeState.setOnClickListener(v -> {
            var p = vm.estado().producto();
            if (p == null) return;
            new MaterialAlertDialogBuilder(vista).setMessage(vista.getString(R.string.confirm_catalog_change, p.nombre))
                    .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.deactivate,
                            (d, w) -> vm.estadoProducto(p.idProducto, false)).show();
        });
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            Producto p = e.producto();
            if (p == null) {
                aviso(b.notice, R.string.no_access);
                visible(b.name, false);
                visible(b.sku, false);
                visible(b.productCategory, false);
                visible(b.stockCard, false);
                visible(b.register, false);
                visible(b.history, false);
                visible(b.price, false);
                visible(b.images, false);
                visible(b.edit, false);
                visible(b.changeState, false);
                visible(b.photo, false);
                b.attributes.removeAllViews();
                return;
            }
            visible(b.name, true);
            visible(b.sku, true);
            b.name.setText(p.nombre);
            b.sku.setText(vista.getString(R.string.stock_sku, p.sku));
            visible(b.productCategory, p.categoria != null);
            if (p.categoria != null) b.productCategory.setText(vista.getString(R.string.stock_category, p.categoria.nombre));
            visible(b.stockCard, e.permite(STOCK));
            visible(b.stock, p.stockConfirmado != null);
            if (p.stockConfirmado != null) b.stock.setText(vista.getString(R.string.stock_units, p.stockConfirmado));
            aviso(b.stockState, p.stockConfirmado == null ? R.string.stock_missing
                    : p.stockConfirmado == 0 ? R.string.stock_depleted
                    : p.stockConfirmado <= p.stockMinimo ? R.string.dashboard_stock_low : 0);
            visible(b.stockTime, e.copia.obtenida != null);
            if (e.copia.obtenida != null) b.stockTime.setText(vista.getString(R.string.updated, fecha(e.copia.obtenida)));
            boolean ventas = "VENTAS".equals(e.destino);
            List<Concepto> acciones = conceptos(p);
            b.register.setText(ventas ? R.string.register_sale : R.string.register_movement);
            b.register.setIconResource(ventas ? R.drawable.njh_outbound : 0);
            visible(b.register, !acciones.isEmpty());
            visible(b.history, e.permite(PROPIO) || e.permite(TODOS));
            b.history.setIconResource(R.drawable.njh_history);
            b.history.setText(e.permite(TODOS) ? R.string.kardex : R.string.my_movements);
            aviso(b.notice, e.enLinea ? 0 : R.string.offline);
            visible(b.price, p.precioVenta != null);
            if (p.precioVenta != null) b.price.setText(vista.getString(R.string.price_value, p.precioVenta.toPlainString()));
            boolean gestionar = e.enLinea && !ventas;
            visible(b.images, e.enLinea && (e.permite("IMAGEN.CONSULTAR") || gestionar && e.permite("IMAGEN.CARGAR")));
            visible(b.edit, gestionar && e.permite("PRODUCTO.EDITAR"));
            visible(b.changeState, gestionar && e.permite("PRODUCTO.CAMBIAR_ESTADO"));
            b.register.setEnabled(!e.ocupado);
            b.history.setEnabled(!e.ocupado);
            b.images.setEnabled(!e.ocupado);
            b.edit.setEnabled(!e.ocupado);
            b.changeState.setEnabled(!e.ocupado);
            b.attributes.removeAllViews();
            fotos.mostrar(b.photo, p, false);
            if (e.enLinea && e.detalle != null && e.detalle.idProducto == p.idProducto) {
                for (ValorAtributo atributo : e.detalle.atributos) {
                    var fila = RowMovementBinding.inflate(inflater, b.attributes, false);
                    fila.summary.setText(atributo.nombre);
                    fila.state.setText(atributo.valor);
                    fila.getRoot().setFocusable(false);
                    fila.getRoot().setClickable(false);
                    b.attributes.addView(fila.getRoot());
                }
            }
        }, () -> vm.ir(Pantalla.CATALOGO));
    }

    void movimiento() {
        var b = ScreenMovementBinding.inflate(inflater);
        obligatorio(b.conceptField);
        obligatorio(b.quantityBox);
        CampoNumerico.unidades(b.quantity, R.string.quantity, 1);
        obligatorio(b.reasonBox);
        List<Concepto> disponibles = new ArrayList<>();
        var borrador = vm.estado();
        Confirmado compensacion = vm.estado().compensacion;
        if (compensacion != null) {
            b.reference.setText(vista.getString(R.string.compensation_reference, compensacion.idMovimiento));
            visible(b.reference, true);
            b.quantity.setText(Integer.toString(Math.abs(compensacion.cantidad)));
            b.quantity.setEnabled(false);
            b.concept.setEnabled(false);
        }
        b.concept.setOnItemClickListener((p, v, index, id) -> {
            borrador.conceptoBorrador = disponibles.get(index);
            Producto producto = vm.estado().producto();
            borrador.revisionBorrador = producto == null ? null : producto.revisionStock;
            vm.emitir();
        });
        b.submit.setOnClickListener(v -> {
            b.quantityBox.setError(null);
            b.reasonBox.setError(null);
            int cantidad;
            try {
                String unidades = texto(b.quantity);
                if (!unidades.matches("[1-9][0-9]{0,9}")) throw new NumberFormatException();
                cantidad = Integer.parseInt(unidades);
            } catch (NumberFormatException e) {
                b.quantityBox.setError(vista.getString(R.string.quantity_error));
                b.quantity.requestFocus();
                return;
            }
            Concepto c = borrador.conceptoBorrador;
            if (c == null) return;
            String motivo = c.ajuste ? ValidacionCampos.normalizar(texto(b.reason).replaceAll("\\R", " ")) : "";
            if (c.ajuste && !ValidacionCampos.texto(motivo, 500)) {
                b.reasonBox.setError(vista.getString(R.string.invalid_input));
                b.reason.requestFocus();
                return;
            }
            vista.ocultarTeclado();
            vm.movimiento(c, cantidad, motivo, c.ajuste ? borrador.revisionBorrador : null);
        });
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            Producto p = e.producto();
            if (p == null) { b.submit.setEnabled(false); aviso(b.status, R.string.no_access); return; }
            b.name.setText(p.nombre);
            b.sku.setText(sku(p));
            List<Concepto> actuales = compensacion == null ? conceptos(p) :
                    e.enLinea && InventarioRepository.permiteCompensar(e.acceso) && p.revisionStock != null
                            ? java.util.Collections.singletonList(compensacion.cantidad > 0 ? Concepto.AJUSTE_NEGATIVO : Concepto.AJUSTE_POSITIVO)
                            : java.util.Collections.emptyList();
            if (b.concept.getAdapter() == null || !disponibles.equals(actuales)) {
                disponibles.clear();
                disponibles.addAll(actuales);
                var textos = new ArrayList<String>();
                for (Concepto c : actuales) textos.add(vista.getString(etiqueta(c)));
                b.concept.setAdapter(opciones(textos));
                if (borrador.conceptoBorrador == null && !disponibles.isEmpty()) {
                    borrador.conceptoBorrador = disponibles.get(0);
                    borrador.revisionBorrador = p.revisionStock;
                }
                b.concept.setText(borrador.conceptoBorrador == null ? "" : vista.getString(etiqueta(borrador.conceptoBorrador)), false);
            }
            var c = borrador.conceptoBorrador;
            visible(b.reasonBox, c != null && c.ajuste);
            boolean desactualizado = c != null && c.ajuste && !java.util.Objects.equals(borrador.revisionBorrador, p.revisionStock);
            boolean autorizado = disponibles.contains(c);
            b.submit.setEnabled(!e.ocupado && autorizado && !desactualizado);
            b.submit.setText(e.ocupado ? R.string.saving : compensacion != null ? R.string.compensate :
                    e.enLinea ? R.string.register_movement : R.string.save_device);
            aviso(b.status, desactualizado ? R.string.review_stock : !autorizado ?
                    e.enLinea ? R.string.no_access : R.string.online_required : error(e.error));
        }, () -> salir(!texto(b.quantity).isEmpty() || !texto(b.reason).isEmpty(), Pantalla.PRODUCTO));
    }

    private List<Concepto> conceptos(Producto p) {
        var e = vm.estado();
        var posibles = new ArrayList<Concepto>();
        if (!e.permite(STOCK)) return posibles;
        for (Concepto c : Concepto.values()) {
            if (c == Concepto.SALIDA_VENTA) continue;
            if (!e.permite(c.permiso) || !e.enLinea && !c.automatico) continue;
            if (c == Concepto.ENTRADA_INICIAL && !Long.valueOf(0).equals(p.revisionStock)) continue;
            if (c.ajuste && p.revisionStock == null) continue;
            posibles.add(c);
        }
        return posibles;
    }

    void resultado() {
        var b = ScreenResultBinding.inflate(inflater);
        b.back.setOnClickListener(v -> vm.ir(vm.estado().producto() == null ? Pantalla.CATALOGO : Pantalla.PRODUCTO));
        b.retry.setOnClickListener(v -> vm.reintentar());
        b.correct.setOnClickListener(v -> vm.formulario(null));
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            Intento i = e.intento();
            if (i == null) { b.state.setText(R.string.no_access); return; }
            var c = Concepto.valueOf(i.movimiento.codigoConcepto);
            int estado = estadoIntento(i);
            int icono = estado == R.string.confirmed ? R.drawable.njh_check_circle : estado == R.string.rejected ?
                    R.drawable.njh_error : estado == R.string.pending_confirm ? R.drawable.njh_cloud_sync : R.drawable.njh_save;
            if (!b.state.getText().equals(vista.getText(estado))) {
                b.state.setText(estado);
                b.state.setCompoundDrawablesRelativeWithIntrinsicBounds(icono, 0, 0, 0);
            }
            int fondo = estado == R.string.confirmed ? vista.getColor(R.color.njh_success) :
                    estado == R.string.rejected ? vista.getColor(R.color.njh_error_container) :
                            MaterialColors.getColor(b.card, com.google.android.material.R.attr.colorTertiaryContainer);
            b.card.setCardBackgroundColor(fondo);
            b.movement.setText(vista.getString(R.string.movement_summary, vista.getText(etiqueta(c)), i.movimiento.cantidad));
            if (e.ocupado && !i.automatico) b.message.setText(R.string.saving);
            else if (e.error != null) b.message.setText(error(e.error));
            else if (estado == R.string.confirmed) b.message.setText(vista.getString(R.string.movement_id, i.idMovimiento));
            else if (estado == R.string.rejected) b.message.setText(i.problema == null ? vista.getText(R.string.request_failed) : i.problema);
            else if (estado == R.string.pending_confirm) b.message.setText(i.automatico ? R.string.uncertain_help : R.string.manual_uncertain_help);
            else b.message.setText(i.automatico ? R.string.pending_help : R.string.manual_pending_help);
            boolean enEspera = estado == R.string.pending_confirm || estado == R.string.pending_send;
            boolean registro = e.permite(c.permiso) && e.permite(STOCK);
            visible(b.retry, !i.automatico && enEspera && e.enLinea && registro && estado != R.string.pending_confirm);
            b.retry.setText(R.string.retry_online);
            b.retry.setEnabled(!e.ocupado);
            visible(b.correct, estado == R.string.rejected && i.movimiento.idMovimientoReferencia == null &&
                    e.producto() != null && conceptos(e.producto()).contains(c));
            b.back.setText(e.producto() == null ? R.string.back : R.string.back_product);
        }, () -> b.back.performClick());
    }

    void kardex() {
        var b = ScreenHistoryBinding.inflate(inflater);
        var adaptador = new FilasConsulta();
        b.rows.setAdapter(adaptador);
        b.retry.setOnClickListener(v -> vm.historial(false));
        b.more.setOnClickListener(v -> vm.historial(true));
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            var p = e.producto();
            b.name.setText(p == null ? vista.getText(R.string.no_access) : p.nombre);
            visible(b.stock, p != null && e.permite(STOCK));
            if (p != null && e.permite(STOCK)) b.stock.setText(vista.getString(R.string.stock_label_value, stock(p)));
            var pendientes = new ArrayList<FilasConsulta.Fila>();
            var confirmados = new ArrayList<FilasConsulta.Fila>();
            boolean autorizado = p != null && (e.permite(PROPIO) || e.permite(TODOS));
            boolean historialRemoto = autorizado && e.enLinea && e.confirmados != null;
            if (autorizado && e.copia != null) {
                for (Intento i : e.copia.intentos) {
                    if (i.movimiento.idProducto != p.idProducto) continue;
                    int estado = estadoIntento(i);
                    if (estado == R.string.confirmed && (historialRemoto || !e.permite(PROPIO))) continue;
                    var grupo = estado == R.string.confirmed ? confirmados : pendientes;
                    var c = Concepto.valueOf(i.movimiento.codigoConcepto);
                    String operacion = i.movimiento.idOperacionMovil;
                    grupo.add(new FilasConsulta.Fila("local:" + operacion,
                            vista.getString(R.string.movement_summary, vista.getText(etiqueta(c)), i.movimiento.cantidad),
                            vista.getString(estado), false, () -> vm.resultado(operacion)));
                }
            }
            if (historialRemoto) {
                for (Confirmado confirmado : e.confirmados) {
                    confirmados.add(new FilasConsulta.Fila("remoto:" + confirmado.idMovimiento,
                            vista.getString(R.string.movement_summary,
                                    vista.getText(etiqueta(Concepto.valueOf(confirmado.codigoConcepto))), confirmado.cantidad),
                            fecha(confirmado.confirmadoEnUtc), false, () -> verConfirmado(confirmado)));
                }
            }
            var filas = new ArrayList<FilasConsulta.Fila>();
            if (autorizado) {
                filas.add(textoKardex(R.string.my_pending, true));
                filas.addAll(pendientes);
                if (pendientes.isEmpty()) filas.add(textoKardex(R.string.no_pending, false));
                filas.add(textoKardex(R.string.confirmed_movements, true));
                filas.addAll(confirmados);
                if (confirmados.isEmpty() && (!e.enLinea || historialRemoto))
                    filas.add(textoKardex(e.enLinea ? R.string.no_confirmed : R.string.no_confirmed_local, false));
            }
            visible(b.rows, autorizado);
            adaptador.submitList(filas);
            visible(b.progress, autorizado && e.enLinea && e.ocupado);
            visible(b.retry, autorizado && e.enLinea && !e.ocupado && (e.error != null || e.confirmados == null));
            visible(b.more, historialRemoto && e.siguiente != null);
            b.more.setEnabled(!e.ocupado);
            aviso(b.status, !autorizado ? R.string.no_access : !e.enLinea ? R.string.offline :
                    e.ocupado ? R.string.history_loading : e.error != null ? R.string.history_error : 0);
        }, () -> vm.ir(Pantalla.PRODUCTO));
    }

    private FilasConsulta.Fila textoKardex(int texto, boolean seccion) {
        return new FilasConsulta.Fila("texto:" + texto, vista.getString(texto), "", seccion, null);
    }

    private void verConfirmado(Confirmado confirmado) {
        var e = vm.estado();
        var concepto = avisoConfirmado(confirmado);
        var dialogo = new MaterialAlertDialogBuilder(vista).setTitle(R.string.confirmed)
                .setMessage(concepto).setNegativeButton(android.R.string.ok, null);
        boolean compensado = e.confirmados != null && e.confirmados.stream().anyMatch(c ->
                Long.valueOf(confirmado.idMovimiento).equals(c.idMovimientoReferencia));
        if (e.enLinea && confirmado.idMovimientoReferencia == null && confirmado.idDetalleVenta == null &&
                !compensado && InventarioRepository.permiteCompensar(e.acceso))
            dialogo.setPositiveButton(R.string.compensate, (d, w) -> vm.formulario(confirmado));
        dialogo.show();
    }

    private String avisoConfirmado(Confirmado confirmado) {
        String detalle = vista.getString(R.string.movement_summary,
                vista.getText(etiqueta(Concepto.valueOf(confirmado.codigoConcepto))), confirmado.cantidad);
        String referencia = vista.getString(R.string.movement_id, confirmado.idMovimiento);
        return detalle + "\n" + referencia + "\n" + fecha(confirmado.confirmadoEnUtc) +
                (confirmado.motivo == null ? "" : "\n" + confirmado.motivo);
    }

    void trabajadores() {
        var b = ScreenWorkersBinding.inflate(inflater);
        b.retry.setOnClickListener(v -> {
            if (vm.estado().enLinea) vm.trabajadores();
            else vm.refrescar();
        });
        b.editRoles.setOnClickListener(v -> vm.rolesEditables(datos -> {
            if (vista.isFinishing() || vista.isDestroyed() || vm.estado().pantalla != Pantalla.TRABAJADORES) return;
            var modal = new MaterialAlertDialogBuilder(vista).setTitle(R.string.edit_roles).setNegativeButton(R.string.cancel, null);
            if (datos.roles.isEmpty()) modal.setMessage(R.string.role_required);
            else modal.setItems(datos.roles.stream().map(r -> r.codigo).toArray(String[]::new),
                    (d, i) -> new VistasAcceso(vista).editarPermisos(datos.roles.get(i), datos.permisos));
            modal.show();
        }));
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            b.pending.removeViews(1, b.pending.getChildCount() - 1);
            b.managed.removeViews(1, b.managed.getChildCount() - 1);
            boolean consultar = e.enLinea && e.permite("USUARIOS.CONSULTAR");
            visible(b.editRoles, consultar && e.acceso.esPropietarioInicial);
            b.editRoles.setEnabled(!e.ocupado);
            if (consultar && e.trabajadores != null) {
                for (Trabajador trabajador : e.trabajadores) {
                    var grupo = "PENDIENTE".equals(trabajador.estado) ? b.pending : b.managed;
                    var fila = RowMovementBinding.inflate(inflater, grupo, false);
                    fila.summary.setText(trabajador.nombreVisible);
                    String estado = vista.getString(etiquetaCuenta(trabajador.estado));
                    fila.state.setText(trabajador.rol == null ? estado : estado + " · " + vista.nombreRol(trabajador.rol));
                    fila.getRoot().setOnClickListener(v -> acciones(trabajador));
                    grupo.addView(fila.getRoot());
                }
            }
            visible(b.noPending, consultar && e.trabajadores != null && b.pending.getChildCount() == 1);
            visible(b.noManaged, consultar && e.trabajadores != null && b.managed.getChildCount() == 1);
            aviso(b.status, !e.enLinea ? R.string.online_required : !consultar ? R.string.no_access :
                    e.ocupado || e.cargaTrabajadores && e.trabajadores == null && e.errorTrabajadores == null
                            ? R.string.checking : error(e.error != null ? e.error : e.errorTrabajadores));
            visible(b.retry, e.permite("USUARIOS.CONSULTAR") && (!e.enLinea || e.errorTrabajadores != null));
            b.retry.setEnabled(!e.ocupado && !e.cargaTrabajadores && !e.cargaCatalogo);
        }, () -> {});
    }

    private void acciones(Trabajador trabajador) {
        var acciones = new LinkedHashMap<String, Integer>();
        switch (trabajador.estado) {
            case "PENDIENTE":
                acciones.put("APROBAR", R.string.approve);
                acciones.put("RECHAZAR", R.string.deny);
                break;
            case "ACTIVO":
                acciones.put("ASIGNAR_ROL", R.string.assign_role);
                acciones.put("SUSPENDER", R.string.suspend);
                break;
            case "SUSPENDIDO":
                acciones.put("REACTIVAR", R.string.reactivate);
                break;
            default: break;
        }
        acciones.entrySet().removeIf(x -> !vm.estado().permite("USUARIOS." + x.getKey()) ||
                requiereRol(x.getKey()) && !vm.estado().permite("USUARIOS.ASIGNAR_ROL"));
        var dialogo = new MaterialAlertDialogBuilder(vista).setTitle(trabajador.nombreVisible)
                .setNegativeButton(R.string.cancel, null);
        if (acciones.isEmpty()) dialogo.setMessage(etiquetaCuenta(trabajador.estado));
        else {
            var codigos = new ArrayList<>(acciones.keySet());
            String[] etiquetas = acciones.values().stream().map(vista::getString).toArray(String[]::new);
            dialogo.setItems(etiquetas, (d, index) -> {
                String accion = codigos.get(index);
                if (requiereRol(accion)) elegirRol(trabajador, accion, etiquetas[index]);
                else new MaterialAlertDialogBuilder(vista)
                        .setMessage(vista.getString(R.string.confirm_account_action, etiquetas[index].toLowerCase(Locale.ROOT),
                                trabajador.nombreVisible))
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(acciones.get(accion), (a, w) -> vm.gestionar(trabajador.idUsuario, accion, null)).show();
            });
        }
        dialogo.show();
    }

    private void elegirRol(Trabajador trabajador, String accion, String titulo) {
        String[] codigos = vm.estado().rolesAsignables.stream().map(rol -> rol.codigo).toArray(String[]::new);
        if (codigos.length == 0) {
            new MaterialAlertDialogBuilder(vista).setMessage(R.string.role_required)
                    .setPositiveButton(android.R.string.ok, null).show();
            return;
        }
        String[] etiquetas = java.util.Arrays.stream(codigos).map(vista::nombreRol).toArray(String[]::new);
        int[] seleccionado = {-1};
        var dialogo = new MaterialAlertDialogBuilder(vista).setTitle(titulo)
                .setSingleChoiceItems(etiquetas, -1, (d, posicion) -> {
                    seleccionado[0] = posicion;
                    ((androidx.appcompat.app.AlertDialog) d).getButton(android.content.DialogInterface.BUTTON_POSITIVE).setEnabled(true);
                }).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, w) -> vm.gestionar(trabajador.idUsuario, accion, codigos[seleccionado[0]])).show();
        dialogo.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setEnabled(false);
    }

    private static boolean requiereRol(String accion) {
        return "APROBAR".equals(accion) || "ASIGNAR_ROL".equals(accion) || "REACTIVAR".equals(accion);
    }

    private static int etiquetaCuenta(String estado) {
        switch (estado) {
            case "PENDIENTE": return R.string.account_pending;
            case "RECHAZADO": return R.string.account_rejected;
            case "SUSPENDIDO": return R.string.account_suspended;
            default: return R.string.account_active;
        }
    }

    void preferencias() {
        var b = ScreenSettingsBinding.inflate(inflater);
        b.edit.setOnClickListener(v -> vm.ir(Pantalla.NEGOCIO));
        b.map.setOnClickListener(v -> vm.ir(Pantalla.MAPA));
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            var negocio = e.copia == null || !e.permite(NEGOCIO) ? null : e.copia.negocio;
            b.business.setText(negocio == null ? "" : negocio.nombreComercial);
            b.address.setText(negocio == null ? "" : negocio.direccionFisica);
            b.phone.setText(negocio == null ? "" : negocio.celular);
            boolean coordenadas = negocio != null && negocio.latitud != null && negocio.longitud != null;
            visible(b.coordinates, BuildConfig.MODO_LOCAL && coordenadas);
            if (coordenadas) b.coordinates.setText(vista.getString(R.string.coordinates_value,
                    negocio.latitud.toPlainString(), negocio.longitud.toPlainString()));
            visible(b.edit, e.enLinea && e.permite("NEGOCIO.EDITAR") && negocio != null);
            visible(b.map, e.enLinea && coordenadas);
        }, () -> {});
    }

    void destino() {
        var b = ScreenDestinationBinding.inflate(inflater);
        b.inventory.setOnClickListener(v -> vm.destino("INVENTARIO"));
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            visible(b.inventory, e.permite(CATALOGO));
            boolean disponible = e.acceso != null && e.acceso.opcionesMenu.stream().anyMatch(o -> o.codigo.equals(e.destino));
            if (!disponible) b.status.setText(R.string.no_access);
            else if (!e.enLinea) b.status.setText(R.string.online_required);
            else b.status.setText(R.string.no_access);
        }, () -> {});
    }

    private void salir(boolean borrador, Pantalla volver) {
        if (vm.estado().ocupado) return;
        if (!borrador) { vm.ir(volver); return; }
        vista.ocultarTeclado();
        new MaterialAlertDialogBuilder(vista).setTitle(R.string.discard).setMessage(R.string.discard_message)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.discard, (d, w) -> vm.ir(volver)).show();
    }

    private ArrayAdapter<String> opciones(List<String> opciones) {
        return new ArrayAdapter<>(vista, android.R.layout.simple_dropdown_item_1line, opciones);
    }

    private String stock(Producto p) {
        if (p.stockConfirmado == null) return vista.getString(R.string.stock_missing);
        if (p.stockConfirmado == 0) return vista.getString(R.string.stock_zero);
        return vista.getString(p.stockConfirmado <= p.stockMinimo ? R.string.stock_low : R.string.stock_units, p.stockConfirmado);
    }

    private String sku(Producto p) { return vista.getString(R.string.sku_category, p.sku, p.categoria.nombre); }
    static String fecha(String iso) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date.from(Instant.parse(iso)));
    }

    private static int estadoIntento(Intento i) {
        switch (i.estado) {
            case "CONFIRMACION_PENDIENTE": return R.string.pending_confirm;
            case "SINCRONIZADA": return R.string.confirmed;
            case "RECHAZADA": return R.string.rejected;
            default: return R.string.pending_send;
        }
    }

    static int etiqueta(Concepto c) {
        switch (c) {
            case ENTRADA_INICIAL: return R.string.initial;
            case ENTRADA_ABASTECIMIENTO: return R.string.supply;
            case SALIDA_ALMACEN: return R.string.warehouse_out;
            case AJUSTE_POSITIVO: return R.string.positive_adjustment;
            case AJUSTE_NEGATIVO: return R.string.negative_adjustment;
            default: return R.string.sale_out;
        }
    }

    private static final class Tarjeta {
        final Producto producto;
        final String nombre, sku, stock, cuentaFotos;
        final Long imagen;

        Tarjeta(Producto producto, String sku, String stock, String cuentaFotos) {
            this.producto = producto;
            nombre = producto.nombre;
            this.sku = sku;
            this.stock = stock;
            this.cuentaFotos = cuentaFotos;
            imagen = producto.idImagenPrincipal;
        }
    }

    private static final DiffUtil.ItemCallback<Tarjeta> CAMBIOS_PRODUCTOS = new DiffUtil.ItemCallback<>() {
        @Override public boolean areItemsTheSame(@NonNull Tarjeta a, @NonNull Tarjeta b) {
            return a.producto.idProducto == b.producto.idProducto;
        }

        @Override public boolean areContentsTheSame(@NonNull Tarjeta a, @NonNull Tarjeta b) {
            return Objects.equals(a.nombre, b.nombre) && a.sku.equals(b.sku) && Objects.equals(a.stock, b.stock)
                    && Objects.equals(a.cuentaFotos, b.cuentaFotos) && Objects.equals(a.imagen, b.imagen);
        }
    };

    private final class Productos extends ListAdapter<Tarjeta, Fila> {
        Productos() {
            super(CAMBIOS_PRODUCTOS);
            setStateRestorationPolicy(StateRestorationPolicy.PREVENT_WHEN_EMPTY);
        }

        @NonNull @Override public Fila onCreateViewHolder(@NonNull ViewGroup parent, int tipo) {
            return new Fila(RowProductBinding.inflate(inflater, parent, false));
        }
        @Override public void onBindViewHolder(@NonNull Fila holder, int position) {
            var tarjeta = getItem(position);
            holder.b.name.setText(tarjeta.nombre);
            holder.b.sku.setText(tarjeta.sku);
            visible(holder.b.stock, tarjeta.stock != null);
            holder.b.stock.setText(tarjeta.stock);
            fotos.mostrar(holder.b.photo, tarjeta.producto, true);
            holder.b.getRoot().setOnClickListener(v -> vm.producto(tarjeta.producto.idProducto));
        }
    }

    private static final class Fila extends RecyclerView.ViewHolder {
        final RowProductBinding b;
        Fila(RowProductBinding b) { super(b.getRoot()); this.b = b; }
    }
}

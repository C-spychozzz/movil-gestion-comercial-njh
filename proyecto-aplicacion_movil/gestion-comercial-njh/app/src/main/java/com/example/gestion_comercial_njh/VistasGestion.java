package com.example.gestion_comercial_njh;

import android.view.LayoutInflater;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;

import com.example.gestion_comercial_njh.databinding.*;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;

import static com.example.gestion_comercial_njh.InventarioViewModel.Pantalla;
import static com.example.gestion_comercial_njh.MainActivity.*;
import static com.example.gestion_comercial_njh.VistasAcceso.texto;
import static com.example.gestion_comercial_njh.data.Contrato.*;

final class VistasGestion {
    private static final String[] TIPOS = {"CADENA", "ENTERO", "DECIMAL", "BOOLEANO", "FECHA"};
    private final MainActivity vista;
    private final InventarioViewModel vm;
    private final LayoutInflater inflater;

    VistasGestion(MainActivity vista) {
        this.vista = vista;
        vm = vista.vm;
        inflater = vista.getLayoutInflater();
    }

    static boolean puedeGestionar(InventarioViewModel.Estado e) {
        if (e.acceso == null) return false;
        return e.acceso.permisos.stream().anyMatch(p -> p.startsWith("CATEGORIA.") || p.startsWith("ATRIBUTO.")) ||
                e.permite("PRODUCTO.CAMBIAR_ESTADO");
    }

    void catalogo() {
        var b = ScreenManageCatalogBinding.inflate(inflater);
        b.newAttribute.setOnClickListener(v -> editarAtributo(null));
        b.retry.setOnClickListener(v -> vm.gestionCatalogo());
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            boolean disponible = e.enLinea && puedeGestionar(e);
            visible(b.newAttribute, disponible && e.permite("ATRIBUTO.CREAR"));
            visible(b.attributesTitle, disponible && e.acceso.permisos.stream().anyMatch(p ->
                    p.startsWith("ATRIBUTO.") || p.endsWith("_ATRIBUTO")));
            visible(b.inactiveTitle, disponible && e.permite("PRODUCTO.CAMBIAR_ESTADO"));
            b.newAttribute.setEnabled(!e.ocupado);
            b.categories.removeAllViews();
            b.attributes.removeAllViews();
            b.inactive.removeAllViews();
            GestionCatalogo datos = e.gestion;
            if (disponible && datos != null) {
                for (Categoria c : datos.categorias) {
                    boolean editable = e.permite("CATEGORIA.EDITAR") || e.permite("CATEGORIA.CAMBIAR_ESTADO") ||
                            e.permite("CATEGORIA.ASIGNAR_ATRIBUTO") || e.permite("CATEGORIA.RETIRAR_ATRIBUTO");
                    fila(b.categories, c.nombre, vista.getString(c.estaActiva ? R.string.active : R.string.inactive),
                            editable ? () -> categoria(c, datos) : null);
                }
                if (b.attributesTitle.getVisibility() == android.view.View.VISIBLE)
                    for (Atributo a : datos.atributos) fila(b.attributes, a.nombre, vista.getString(tipoEtiqueta(a.tipoDato)),
                            e.permite("ATRIBUTO.EDITAR") ? () -> editarAtributo(a) : null);
                if (e.permite("PRODUCTO.CAMBIAR_ESTADO"))
                    for (Producto p : datos.inactivos) fila(b.inactive, p.nombre, p.sku,
                            () -> confirmar(p.nombre, R.string.activate, () -> vm.estadoProducto(p.idProducto, true)));
            }
            int mensaje = !e.enLinea ? R.string.online_required : !disponible ? R.string.no_access :
                    e.ocupado ? R.string.checking : error(e.error);
            if (mensaje == 0 && datos != null && datos.categorias.isEmpty() && datos.atributos.isEmpty() && datos.inactivos.isEmpty())
                mensaje = R.string.empty_catalog;
            aviso(b.status, mensaje);
            visible(b.retry, disponible && !e.ocupado && (e.error != null || datos == null));
        }, () -> vm.ir(Pantalla.CATALOGO));
    }

    private void categoria(Categoria categoria, GestionCatalogo datos) {
        var e = vm.estado();
        if (e.ocupado) return;
        var acciones = new LinkedHashMap<Integer, Runnable>();
        if (e.permite("CATEGORIA.EDITAR")) acciones.put(R.string.edit_category, () -> editarCategoria(categoria));
        if (e.permite("CATEGORIA.CAMBIAR_ESTADO")) {
            int accion = categoria.estaActiva ? R.string.deactivate : R.string.activate;
            acciones.put(accion, () -> confirmar(categoria.nombre, accion,
                    () -> vm.estadoCategoria(categoria.idCategoria, !categoria.estaActiva)));
        }
        if (e.permite("CATEGORIA.ASIGNAR_ATRIBUTO") && !datos.atributos.isEmpty())
            acciones.put(R.string.assign_attribute, () -> elegirAtributo(categoria, datos, false));
        if (e.permite("CATEGORIA.RETIRAR_ATRIBUTO") &&
                datos.vinculados.stream().anyMatch(a -> a.idCategoria == categoria.idCategoria))
            acciones.put(R.string.remove_attribute, () -> elegirAtributo(categoria, datos, true));
        if (acciones.isEmpty()) return;
        String[] textos = acciones.keySet().stream().map(vista::getString).toArray(String[]::new);
        var llamadas = new ArrayList<>(acciones.values());
        new MaterialAlertDialogBuilder(vista).setTitle(categoria.nombre).setItems(textos, (d, i) -> llamadas.get(i).run())
                .setNegativeButton(R.string.cancel, null).show();
    }

    void editarCategoria(Categoria categoria) {
        var b = FormCategoryBinding.inflate(inflater);
        VistasAcceso.obligatorio(b.getRoot());
        if (categoria != null) b.name.setText(categoria.nombre);
        var dialogo = new MaterialAlertDialogBuilder(vista).setTitle(categoria == null ? R.string.new_category : R.string.edit_category)
                .setMessage(R.string.required_fields)
                .setView(b.getRoot()).setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.save, null).show();
        dialogo.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!ValidacionCampos.texto(texto(b.name), 150)) { b.getRoot().setError(vista.getString(R.string.invalid_input)); return; }
            vm.editarCategoria(categoria == null ? null : categoria.idCategoria, texto(b.name));
            dialogo.dismiss();
        });
    }

    private void editarAtributo(Atributo atributo) {
        var b = FormAttributeBinding.inflate(inflater);
        VistasAcceso.obligatorio(b.nameField);
        VistasAcceso.obligatorio(b.typeField);
        var nombres = new ArrayList<String>();
        for (String tipo : TIPOS) nombres.add(vista.getString(tipoEtiqueta(tipo)));
        b.type.setAdapter(new ArrayAdapter<>(vista, android.R.layout.simple_dropdown_item_1line, nombres));
        int[] seleccionado = {0};
        if (atributo != null) {
            b.name.setText(atributo.nombre);
            for (int i = 0; i < TIPOS.length; i++) if (TIPOS[i].equals(atributo.tipoDato)) seleccionado[0] = i;
        }
        b.type.setText(nombres.get(seleccionado[0]), false);
        b.type.setOnItemClickListener((p, v, i, id) -> seleccionado[0] = i);
        var dialogo = new MaterialAlertDialogBuilder(vista).setTitle(atributo == null ? R.string.new_attribute : R.string.edit_attribute)
                .setView(b.getRoot()).setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.save, null).show();
        dialogo.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!ValidacionCampos.texto(texto(b.name), 150)) { b.name.setError(vista.getString(R.string.invalid_input)); return; }
            vm.guardarAtributo(atributo == null ? null : atributo.idAtributo, new Atributo(texto(b.name), TIPOS[seleccionado[0]]));
            dialogo.dismiss();
        });
    }

    private void elegirAtributo(Categoria categoria, GestionCatalogo datos, boolean retirar) {
        var opciones = new ArrayList<Atributo>();
        if (retirar) {
            for (Atributo a : datos.vinculados) if (a.idCategoria == categoria.idCategoria) opciones.add(a);
        } else opciones.addAll(datos.atributos);
        String[] nombres = opciones.stream().map(a -> a.nombre).toArray(String[]::new);
        new MaterialAlertDialogBuilder(vista).setTitle(retirar ? R.string.remove_attribute : R.string.assign_attribute)
                .setItems(nombres, (d, i) -> {
                    Atributo a = opciones.get(i);
                    if (retirar) confirmar(a.nombre, R.string.remove_attribute, () -> vm.vinculo(categoria.idCategoria, a.idAtributo, null));
                    else new MaterialAlertDialogBuilder(vista).setTitle(a.nombre).setItems(new String[]{
                                    vista.getString(R.string.attribute_optional), vista.getString(R.string.attribute_required)},
                            (dd, posicion) -> vm.vinculo(categoria.idCategoria, a.idAtributo, posicion == 1))
                            .setNegativeButton(R.string.cancel, null).show();
                }).setNegativeButton(R.string.cancel, null).show();
    }

    void imagenes() {
        var b = ScreenImagesBinding.inflate(inflater);
        b.pick.setOnClickListener(v -> vista.seleccionarImagen());
        b.upload.setOnClickListener(v -> vm.subirImagen());
        b.refresh.setOnClickListener(v -> vm.cargarListaImagenes());
        b.remove.setOnClickListener(v -> new MaterialAlertDialogBuilder(vista).setMessage(R.string.image_remove_confirm)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.remove_image,
                        (d, w) -> vm.retirarImagen(vm.estado().imagenSeleccionada)).show());
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            Producto producto = e.producto();
            boolean disponible = e.enLinea && producto != null;
            boolean leer = disponible && e.permite("IMAGEN.CONSULTAR");
            boolean cargar = disponible && e.permite("IMAGEN.CARGAR");
            boolean seleccionada = cargar && e.cargaImagen != null;
            b.name.setText(producto == null ? "" : producto.nombre);
            b.images.removeAllViews();
            if (leer && e.imagenes != null) {
                int i = 0;
                for (Imagen imagen : e.imagenes) fila(b.images, vista.getString(R.string.image_item, ++i), "",
                        () -> vm.verImagen(imagen, Math.min(1440, Math.max(328, b.preview.getWidth()))));
            }
            visible(b.preview, leer && e.imagenVisible != null);
            b.preview.setImageBitmap(leer ? e.imagenVisible : null);
            visible(b.pick, cargar && !seleccionada);
            visible(b.uploadPreview, seleccionada);
            b.uploadPreview.setImageBitmap(seleccionada ? e.cargaImagen.vistaPrevia : null);
            visible(b.upload, seleccionada);
            visible(b.remove, leer && e.permite("IMAGEN.RETIRAR") && e.imagenSeleccionada > 0);
            visible(b.refresh, leer && !e.ocupado && (e.error != null || e.imagenes == null));
            b.pick.setEnabled(!e.ocupado);
            b.upload.setEnabled(!e.ocupado);
            b.remove.setEnabled(!e.ocupado);
            b.upload.setText(e.error != null && seleccionada ? R.string.retry_online : R.string.upload_image);
            aviso(b.status, !e.enLinea ? R.string.online_required : !disponible ? R.string.no_access :
                    e.ocupado ? R.string.saving : e.error != null ? error(e.error) : seleccionada ?
                            R.string.selected_image : leer && e.imagenes != null && e.imagenes.isEmpty() ? R.string.no_images : 0);
        }, () -> vm.ir(Pantalla.PRODUCTO));
    }

    private void confirmar(String nombre, int etiqueta, Runnable accion) {
        new MaterialAlertDialogBuilder(vista).setMessage(vista.getString(R.string.confirm_catalog_change, nombre))
                .setNegativeButton(R.string.cancel, null).setPositiveButton(etiqueta, (d, w) -> accion.run()).show();
    }

    private void fila(LinearLayout grupo, String titulo, String subtitulo, Runnable accion) {
        var b = RowMovementBinding.inflate(inflater, grupo, false);
        b.summary.setText(titulo);
        b.state.setText(subtitulo);
        visible(b.state, !subtitulo.isEmpty());
        b.getRoot().setFocusable(accion != null);
        b.getRoot().setClickable(accion != null);
        if (accion != null) b.getRoot().setOnClickListener(v -> { if (!vm.estado().ocupado) accion.run(); });
        grupo.addView(b.getRoot());
    }

    static int tipoEtiqueta(String tipo) {
        switch (tipo) {
            case "ENTERO": return R.string.type_integer;
            case "DECIMAL": return R.string.type_decimal;
            case "BOOLEANO": return R.string.type_boolean;
            case "FECHA": return R.string.type_date;
            default: return R.string.type_text;
        }
    }
}

package com.example.gestion_comercial_njh;

import android.view.View;
import android.widget.EditText;

import com.example.gestion_comercial_njh.databinding.ScreenLoginBinding;
import com.example.gestion_comercial_njh.databinding.ScreenOwnerBinding;
import com.example.gestion_comercial_njh.databinding.ScreenSetupBinding;
import com.example.gestion_comercial_njh.databinding.ScreenSetupBusinessBinding;
import com.example.gestion_comercial_njh.databinding.PermissionDialogHeaderBinding;
import com.example.gestion_comercial_njh.databinding.RowSetupRoleBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.example.gestion_comercial_njh.databinding.ScreenSetupCompleteBinding;
import com.example.gestion_comercial_njh.databinding.ScreenStatusBinding;
import com.google.android.material.checkbox.MaterialCheckBox;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import static com.example.gestion_comercial_njh.InventarioViewModel.Pantalla;
import static com.example.gestion_comercial_njh.MainActivity.*;
import static com.example.gestion_comercial_njh.data.Contrato.*;

final class VistasAcceso {
    private final MainActivity vista;
    private final InventarioViewModel vm;

    VistasAcceso(MainActivity vista) { this.vista = vista; vm = vista.vm; }

    void login() {
        var b = ScreenLoginBinding.inflate(vista.getLayoutInflater());
        var correo = new CampoValidado(b.emailField, b.email, valor -> errorCorreo(valor, true));
        var clave = new CampoValidado(b.passwordField, b.password, valor -> errorClave(valor, true));
        b.signIn.setOnClickListener(v -> {
            if (validarCampos(correo, clave)) {
                vista.ocultarTeclado();
                vm.autenticar(correo.valor(), clave.valor());
            }
        });
        b.password.setOnEditorActionListener((campo, accion, evento) -> {
            if (accion != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) return false;
            if (b.signIn.isEnabled()) b.signIn.performClick();
            return true;
        });
        b.recover.setOnClickListener(v -> {
            if (!validarCampos(correo)) return;
            vista.ocultarTeclado();
            vm.recuperarClave(correo.valor(), () -> {
                if (!vista.isFinishing() && !vista.isDestroyed())
                    new MaterialAlertDialogBuilder(vista).setTitle(R.string.recover_password)
                            .setMessage(R.string.recover_password_sent).setPositiveButton(android.R.string.ok, null).show();
            });
        });
        b.retry.setOnClickListener(v -> vm.consultarAcceso());
        b.register.setOnClickListener(v -> vm.registro(false));
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            vista.mostrarMarca(b.brand, "PROPIETARIO_REGISTRADO".equals(e.inicio) ? vista.nombreMarca() : "");
            visible(b.register, "PROPIETARIO_REGISTRADO".equals(e.inicio));
            b.register.setEnabled(!e.ocupado && !"FIREBASE_SIN_CONFIGURAR".equals(e.error));
            visible(b.signInForm, e.inicio != null);
            b.signIn.setEnabled(!e.ocupado && !"FIREBASE_SIN_CONFIGURAR".equals(e.error));
            visible(b.recover, !BuildConfig.AUTENTICACION_LOCAL);
            b.recover.setEnabled(b.signIn.isEnabled());
            int mensaje = e.ocupado ? R.string.checking : error(e.error);
            if (mensaje == 0 && e.sesionVencida) mensaje = R.string.session_idle;
            if (mensaje == 0 && "REGISTRO_NO_HABILITADO".equals(e.inicio)) mensaje = R.string.no_registration;
            aviso(b.status, mensaje);
            visible(b.retry, !e.ocupado && ("SIN_CONEXION".equals(e.error) || "FIREBASE_SIN_CONFIGURAR".equals(e.error)));
        }, () -> {});
    }

    void propietario() {
        var b = ScreenOwnerBinding.inflate(vista.getLayoutInflater());
        var nombres = new CampoValidado(b.givenNamesField, b.givenNames,
                valor -> NOMBRES.matcher(valor).matches() ? 0 : R.string.owner_invalid_given_names);
        var apellidos = new CampoValidado(b.familyNamesField, b.familyNames,
                valor -> APELLIDOS.matcher(valor).matches() ? 0 : R.string.owner_invalid_family_names);
        var correo = new CampoValidado(b.emailField, b.email, valor -> errorCorreo(valor, vm.estado().retomando));
        var clave = new CampoValidado(b.passwordField, b.password, valor -> errorClave(valor, vm.estado().retomando));
        b.submit.setOnClickListener(v -> {
            CampoValidado[] campos = vm.estado().verificarCorreo
                    ? new CampoValidado[]{nombres, apellidos} : new CampoValidado[]{nombres, apellidos, correo, clave};
            if (!validarCampos(campos)) return;
            if (vm.estado().verificarCorreo) vm.guardarNombreRegistro(nombres.valor(), apellidos.valor());
            else vm.autenticarPropietario(correo.valor(), clave.valor(),
                    nombres.valor(), apellidos.valor());
        });
        b.resend.setOnClickListener(v -> vm.reenviar());
        b.resume.setOnClickListener(v -> vm.registro(true));
        Runnable atras = () -> {
            if (vm.estado().ocupado) return;
            if (vm.estado().verificarCorreo) vm.cerrar();
            else if (vm.estado().retomando) vm.registro(false);
            else if (vm.estado().registroTrabajador) vm.cerrar();
        };
        b.back.setOnClickListener(v -> atras.run());
        b.signInLink.setOnClickListener(v -> vm.cerrar());
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            int titulo = e.retomando ? R.string.resume_owner : e.registroTrabajador ? R.string.create_account : R.string.register_owner;
            boolean limitarClave = !e.retomando;
            if ((b.password.getFilters().length > 0) != limitarClave) {
                b.password.setFilters(limitarClave
                        ? new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(16)}
                        : new android.text.InputFilter[0]);
                clave.limpiarError();
            }
            b.title.setText(e.verificarCorreo ? R.string.verify_email : titulo);
            boolean requiereNombre = !e.verificarCorreo || !vm.tieneNombreRegistro();
            visible(b.requiredFields, requiereNombre);
            visible(b.givenNamesField, requiereNombre);
            visible(b.familyNamesField, requiereNombre);
            visible(b.submit, requiereNombre);
            visible(b.credentials, !e.verificarCorreo);
            visible(b.resend, e.verificarCorreo);
            visible(b.resume, !e.verificarCorreo && !e.retomando &&
                    ("ERROR_EMAIL_ALREADY_IN_USE".equals(e.error) || BuildConfig.AUTENTICACION_LOCAL && !e.registroTrabajador && e.error != null));
            visible(b.back, !e.registroTrabajador && (e.verificarCorreo || e.retomando));
            visible(b.signInLink, e.registroTrabajador);
            b.signInLink.setEnabled(!e.ocupado);
            b.submit.setText(e.verificarCorreo ? R.string.save_registration_name :
                    e.retomando ? R.string.resume_owner : R.string.create_account);
            b.submit.setEnabled(!e.ocupado);
            b.back.setEnabled(!e.ocupado);
            b.resend.setEnabled(!e.ocupado);
            b.resume.setEnabled(!e.ocupado);
            aviso(b.status, e.ocupado && !e.verificarCorreo ? R.string.checking : e.error != null ? error(e.error) :
                    e.verificarCorreo ? R.string.check_email_help : 0);
        }, atras);
    }

    private static final String LETRAS = "[A-Za-zÁÉÍÓÚáéíóúÜüÑñ]+";
    private static final String PARTICULA = "(?:(?:[Dd]e(?: [Ll](?:a|os|as))?|[Dd]el|[Ll](?:a|os|as)|[Ss]an(?:ta|to)?) )?";
    private static final String APELLIDO = PARTICULA + LETRAS + "(?:-" + PARTICULA + LETRAS + ")?";
    private static final java.util.regex.Pattern NOMBRES =
            java.util.regex.Pattern.compile("^(?=.{2,35}$)" + LETRAS + "(?:[ -]" + LETRAS + ")?$");
    private static final java.util.regex.Pattern APELLIDOS =
            java.util.regex.Pattern.compile("^(?=.{2,80}$)" + APELLIDO + "(?: " + APELLIDO + ")?$");
    private static final java.util.regex.Pattern CORREO = java.util.regex.Pattern.compile(
            "^(?=.{6,254}$)[a-zA-Z0-9._%+-]+@[a-zA-Z0-9-]+(?:\\.[a-zA-Z0-9-]+)*\\.[a-zA-Z]{2,}$");
    private static final String SIMBOLOS = "\\x21-\\x2F\\x3A-\\x40\\x5B-\\x60\\x7B-\\x7E";
    private static final java.util.regex.Pattern CLAVE = java.util.regex.Pattern.compile(
            "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[" + SIMBOLOS + "])[A-Za-z\\d" + SIMBOLOS + "]{8,16}$");

    static final class CampoValidado {
        final EditText entrada;
        private final com.google.android.material.textfield.TextInputLayout campo;
        private final java.util.function.ToIntFunction<String> regla;
        private final Runnable evaluar = this::validar;
        private boolean editado;

        CampoValidado(com.google.android.material.textfield.TextInputLayout campo, EditText entrada,
                      java.util.function.ToIntFunction<String> regla) {
            this(campo, entrada, true, regla);
        }

        CampoValidado(com.google.android.material.textfield.TextInputLayout campo, EditText entrada,
                      boolean requerido, java.util.function.ToIntFunction<String> regla) {
            this.campo = campo;
            this.entrada = entrada;
            this.regla = regla;
            if (requerido) obligatorio(campo);
            entrada.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    editado = true;
                    limpiarError();
                    entrada.postDelayed(evaluar, 650);
                }
                @Override public void afterTextChanged(android.text.Editable s) {}
            });
            entrada.setOnFocusChangeListener((v, enfocado) -> {
                if (!enfocado && editado) {
                    if (entrada.getId() != R.id.password && !valor().contentEquals(entrada.getText()))
                        entrada.setText(valor());
                    validar();
                }
            });
            entrada.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {}
                @Override public void onViewDetachedFromWindow(View v) { entrada.removeCallbacks(evaluar); }
            });
        }

        String valor() {
            return entrada.getId() == R.id.password ? entrada.getText().toString() : texto(entrada);
        }

        void limpiarError() {
            entrada.removeCallbacks(evaluar);
            campo.setError(null);
        }

        boolean validar() {
            entrada.removeCallbacks(evaluar);
            int mensaje = regla.applyAsInt(valor());
            campo.setError(mensaje == 0 ? null : campo.getContext().getText(mensaje));
            return mensaje == 0;
        }
    }

    static void obligatorio(com.google.android.material.textfield.TextInputLayout campo) {
        var etiqueta = new android.text.SpannableString(campo.getHint() + " *");
        etiqueta.setSpan(new android.text.style.ForegroundColorSpan(campo.getContext().getColor(R.color.njh_error)),
                etiqueta.length() - 1, etiqueta.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        campo.setHint(etiqueta);
    }

    void roles() {
        var b = ScreenSetupBinding.inflate(vista.getLayoutInflater());
        var etiquetas = etiquetasPermisos();
        var creados = vm.estado().rolesIniciales;
        var permisos = vm.estado().roles.get(0).permisos;
        var nombre = new CampoValidado(b.roleField, b.roleName, valor -> {
            String codigo = valor.toUpperCase(java.util.Locale.ROOT);
            if (!codigo.matches("(?=.{3,35}$)[A-ZÁÉÍÓÚÜÑ0-9]+(?: [A-ZÁÉÍÓÚÜÑ0-9]+)?")) return R.string.role_name_invalid;
            return codigo.equals("PROPIETARIO") || creados.stream().anyMatch(r -> r.codigo.equals(codigo))
                    ? R.string.role_name_used : 0;
        });
        Runnable mostrarRoles = () -> {
            b.rolePermissions.removeAllViews();
            for (Rol rol : creados) {
                var fila = RowSetupRoleBinding.inflate(vista.getLayoutInflater(), b.rolePermissions, false);
                fila.name.setText(rol.codigo);
                fila.permissions.setContentDescription(vista.getString(R.string.view_role_permissions, rol.codigo));
                fila.permissions.setOnClickListener(v ->
                        elegirPermisos(rol.codigo, permisos, rol.permisos, etiquetas, marcados -> rol.permisos = marcados));
                b.rolePermissions.addView(fila.getRoot());
            }
        };
        b.add.setOnClickListener(v -> {
            if (!nombre.validar()) { b.roleName.requestFocus(); return; }
            String codigo = nombre.valor().toUpperCase(java.util.Locale.ROOT);
            elegirPermisos(codigo, permisos, java.util.Collections.emptyList(), etiquetas, marcados -> {
                creados.add(new Rol(codigo, marcados));
                b.roleName.setText("");
                nombre.limpiarError();
                aviso(b.status, 0);
                mostrarRoles.run();
            });
        });
        b.submit.setOnClickListener(v -> {
            if (creados.isEmpty()) aviso(b.status, R.string.role_required);
            else vm.ir(Pantalla.NEGOCIO_INICIAL);
        });
        vista.mostrar(b.getRoot(), mostrarRoles, vm::cerrar);
    }

    void editarPermisos(Rol rol, List<String> permisos) {
        elegirPermisos(rol.codigo, permisos, rol.permisos, etiquetasPermisos(), seleccion ->
                vm.editarRol(new Rol(rol.codigo, seleccion), () -> android.widget.Toast.makeText(vista,
                        R.string.role_permissions_saved, android.widget.Toast.LENGTH_SHORT).show()));
    }

    private void elegirPermisos(String codigo, List<String> permisos, List<String> actuales,
                                LinkedHashMap<String, String> etiquetas, java.util.function.Consumer<List<String>> guardar) {
        String[] opciones = permisos.stream().map(p -> etiquetas.getOrDefault(p, p)).toArray(String[]::new);
        boolean[] seleccion = new boolean[opciones.length];
        for (int i = 0; i < seleccion.length; i++) seleccion[i] = actuales.contains(permisos.get(i));
        var encabezado = PermissionDialogHeaderBinding.inflate(vista.getLayoutInflater());
        var dialogo = new MaterialAlertDialogBuilder(vista).setCustomTitle(encabezado.getRoot())
                .setMultiChoiceItems(opciones, seleccion, (d, i, marcado) -> seleccion[i] = marcado)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.save, null).show();
        encabezado.selectAll.setOnClickListener(v -> cambiarSeleccion(encabezado, dialogo, seleccion, anterior -> true));
        encabezado.clearSelection.setOnClickListener(v -> cambiarSeleccion(encabezado, dialogo, seleccion, anterior -> false));
        encabezado.invertSelection.setOnClickListener(v -> cambiarSeleccion(encabezado, dialogo, seleccion, anterior -> !anterior));
        dialogo.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(boton -> {
            var marcados = new ArrayList<String>();
            for (int i = 0; i < opciones.length; i++) if (seleccion[i]) marcados.add(permisos.get(i));
            if (marcados.isEmpty()) { encabezado.title.setText(R.string.choose_permissions); return; }
            for (String permiso : marcados) {
                String faltante = permisoFaltante(marcados, permiso);
                if (faltante != null) {
                    encabezado.title.setText(vista.getString(R.string.permission_dependency, codigo,
                            etiquetas.getOrDefault(permiso, permiso), etiquetas.getOrDefault(faltante, faltante)));
                    return;
                }
            }
            guardar.accept(marcados);
            dialogo.dismiss();
        });
    }

    private void cambiarSeleccion(PermissionDialogHeaderBinding encabezado, androidx.appcompat.app.AlertDialog dialogo,
                                  boolean[] seleccion, java.util.function.Predicate<Boolean> marcar) {
        for (int i = 0; i < seleccion.length; i++) {
            seleccion[i] = marcar.test(seleccion[i]);
            dialogo.getListView().setItemChecked(i, seleccion[i]);
        }
        encabezado.title.setText(R.string.choose_permissions);
    }

    void negocioInicial(VistasConsultas consultas) {
        formularioNegocio(consultas, vm.estado().negocioInicial, true);
    }

    void editarNegocio(VistasConsultas consultas) {
        vm.estado().imagotipoBorrador = vista.imagotipoGuardado();
        var datos = new Negocio();
        var copia = vm.estado().copia;
        if (copia != null && copia.negocio != null) {
            var original = copia.negocio;
            datos.nombreComercial = original.nombreComercial;
            datos.direccionFisica = original.direccionFisica;
            datos.celular = original.celular;
            datos.latitud = original.latitud;
            datos.longitud = original.longitud;
        }
        formularioNegocio(consultas, datos, false);
    }

    private void formularioNegocio(VistasConsultas consultas, Negocio datos, boolean inicial) {
        var b = ScreenSetupBusinessBinding.inflate(vista.getLayoutInflater());
        b.businessField.setHint(R.string.initial_business_name);
        visible(b.setupHeading, inicial);
        b.business.setText(datos.nombreComercial);
        b.address.setText(datos.direccionFisica);
        b.phone.setText(datos.celular);
        var nombre = new CampoValidado(b.businessField, b.business,
                valor -> (inicial ? !valor.trim().isEmpty() : ValidacionCampos.texto(valor, 150)) ? 0 : R.string.invalid_input);
        var celular = new CampoValidado(b.phoneField, b.phone,
                valor -> valor.matches("(?!([0-9])\\1{8}$)[0-9]{9}") ? 0 : R.string.business_phone_invalid);
        var direccion = new CampoValidado(b.addressField, b.address, false,
                valor -> (inicial ? valor.matches("[\\p{L}0-9 .-]*") : ValidacionCampos.direccion(valor))
                        ? 0 : R.string.business_address_invalid);
        Runnable guardar = () -> {
            datos.nombreComercial = texto(b.business);
            datos.direccionFisica = texto(b.address);
            datos.celular = celular.valor();
        };
        Runnable volver = () -> { guardar.run(); vm.ir(inicial ? Pantalla.ROLES : Pantalla.PREFERENCIAS); };
        b.back.setOnClickListener(v -> volver.run());
        b.chooseMark.setContentDescription(vista.getString(R.string.choose_business_mark));
        b.chooseMark.setOnClickListener(v -> { guardar.run(); vista.seleccionarImagotipo(); });
        b.removeMark.setOnClickListener(v -> {
            vm.estado().imagotipoBorrador = null;
            vm.emitir();
        });
        b.markPreview.setOnClickListener(v -> vista.abrirImagotipo(vm.estado().imagotipoBorrador));
        b.map.setOnClickListener(v -> consultas.elegirUbicacion(datos, vm::emitir, !inicial && BuildConfig.MODO_LOCAL));
        b.submit.setOnClickListener(v -> {
            if (!(nombre.validar() & direccion.validar() & celular.validar())) return;
            guardar.run();
            vista.ocultarTeclado();
            String marca = vm.estado().imagotipoBorrador;
            Runnable guardarMarca = () -> vista.guardarMarca(datos.nombreComercial, marca);
            if (inicial) vm.configurar(new Configuracion(datos.nombreComercial, datos.direccionFisica, datos.latitud,
                    datos.longitud, new ArrayList<>(vm.estado().rolesIniciales), datos.celular), guardarMarca);
            else vm.editarNegocio(datos, guardarMarca);
        });
        vista.mostrar(b.getRoot(), () -> {
            b.location.setText(datos.latitud == null ? "" : inicial ? vista.getString(R.string.location_selected) : vista.getString(R.string.coordinates_value,
                    datos.latitud.toPlainString(), datos.longitud.toPlainString()));
            visible(b.location, datos.latitud != null);
            var e = vm.estado();
            vista.mostrarImagotipo(b.markPreview, e.imagotipoBorrador);
            boolean editar = !e.ocupado && (inicial || e.enLinea && e.permite("NEGOCIO.EDITAR"));
            b.chooseMark.setEnabled(editar);
            b.removeMark.setEnabled(editar);
            if (!inicial) b.map.setEnabled(editar);
            b.submit.setEnabled(editar);
            visible(b.removeMark, !inicial && e.imagotipoBorrador != null);
            aviso(b.status, vm.estado().ocupado ? R.string.saving : error(vm.estado().error));
        }, volver);
    }

    private LinkedHashMap<String, String> etiquetasPermisos() {
        String[] claves = vista.getResources().getStringArray(R.array.permission_codes);
        String[] valores = vista.getResources().getStringArray(R.array.permission_labels);
        var etiquetas = new LinkedHashMap<String, String>();
        for (int i = 0; i < claves.length; i++) etiquetas.put(claves[i], valores[i]);
        return etiquetas;
    }

    private static String permisoFaltante(List<String> permisos, String seleccionado) {
        boolean movimiento = seleccionado.startsWith("INVENTARIO.REGISTRAR_") ||
                seleccionado.equals("VENTAS.REGISTRAR_SALIDA") || seleccionado.equals("INVENTARIO.COMPENSAR_MOVIMIENTO");
        boolean inventario = movimiento || seleccionado.startsWith("KARDEX.") || seleccionado.startsWith("PRODUCTO.") ||
                seleccionado.startsWith("CATEGORIA.") || seleccionado.startsWith("ATRIBUTO.") ||
                seleccionado.startsWith("IMAGEN.") || seleccionado.equals(STOCK);
        if (inventario && !permisos.contains(CATALOGO)) return CATALOGO;
        if ((movimiento || seleccionado.equals("REPORTES.CONSULTAR_STOCK")) && !permisos.contains(STOCK)) return STOCK;
        if (seleccionado.equals("NEGOCIO.EDITAR") && !permisos.contains(NEGOCIO)) return NEGOCIO;
        if (seleccionado.startsWith("USUARIOS.") && !permisos.contains("USUARIOS.CONSULTAR"))
            return "USUARIOS.CONSULTAR";
        if (seleccionado.equals("INVENTARIO.COMPENSAR_MOVIMIENTO")) {
            if (!permisos.contains("INVENTARIO.REGISTRAR_AJUSTE")) return "INVENTARIO.REGISTRAR_AJUSTE";
            if (!permisos.contains(TODOS)) return TODOS;
        }
        return null;
    }

    void completo() {
        var b = ScreenSetupCompleteBinding.inflate(vista.getLayoutInflater());
        b.panel.setOnClickListener(v -> vm.entrarPanel());
        vista.mostrar(b.getRoot(), () -> {}, vm::entrarPanel);
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            b.successMark.setAlpha(0f);
            b.successMark.setScaleX(0.86f);
            b.successMark.setScaleY(0.86f);
            b.successMark.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
    }

    void estado() {
        var b = ScreenStatusBinding.inflate(vista.getLayoutInflater());
        b.retry.setOnClickListener(v -> vm.consultarAcceso());
        b.resume.setOnClickListener(v -> vm.registro(true));
        b.logout.setOnClickListener(v -> vm.cerrar());
        vista.mostrar(b.getRoot(), () -> {
            var e = vm.estado();
            String cuenta = e.acceso == null ? "" : e.acceso.estado;
            int titulo;
            switch (cuenta) {
                case "PENDIENTE": titulo = R.string.pending_account; break;
                case "SUSPENDIDO": titulo = R.string.suspended_account; break;
                case "RECHAZADO": titulo = R.string.rejected_account; break;
                case "SIN_VINCULAR": titulo = R.string.unlinked_account; break;
                default: titulo = R.string.validate_online;
            }
            b.title.setText(titulo);
            aviso(b.message, e.ocupado ? R.string.checking : error(e.error));
            visible(b.retry, e.error != null || "PENDIENTE".equals(cuenta) || cuenta.isEmpty());
            visible(b.resume, "SIN_VINCULAR".equals(cuenta) && "REGISTRO_HABILITADO".equals(e.inicio));
            b.retry.setEnabled(!e.ocupado);
            b.logout.setEnabled(!e.ocupado);
        }, vm::cerrar);
    }

    private static boolean validarCampos(CampoValidado... campos) {
        CampoValidado primeroInvalido = null;
        for (var campo : campos) {
            if (!campo.validar() && primeroInvalido == null) primeroInvalido = campo;
        }
        if (primeroInvalido == null) return true;
        primeroInvalido.entrada.requestFocus();
        return false;
    }

    private static int errorCorreo(String valor, boolean cuentaExistente) {
        if (CORREO.matcher(valor).matches() ||
                cuentaExistente && android.util.Patterns.EMAIL_ADDRESS.matcher(valor).matches()) return 0;
        return R.string.owner_invalid_email;
    }

    private static int errorClave(String valor, boolean cuentaExistente) {
        if (valor.isEmpty()) return R.string.owner_required_password;
        return cuentaExistente || CLAVE.matcher(valor).matches() ? 0 : R.string.owner_invalid_password;
    }

    static String texto(EditText campo) {
        return campo.getText() == null ? "" : ValidacionCampos.normalizar(campo.getText().toString());
    }
    static BigDecimal decimalOpcional(EditText campo) {
        String valor = texto(campo);
        return valor.isEmpty() ? null : new BigDecimal(valor.replace(',', '.'));
    }
}

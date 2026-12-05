using System.Text.RegularExpressions;
using Inventario.Application;
using Microsoft.EntityFrameworkCore;

namespace Inventario.Infrastructure;

public sealed class InventarioDbContext(DbContextOptions<InventarioDbContext> options) : DbContext(options)
{
    protected override void OnModelCreating(ModelBuilder m)
    {
        var estado = m.Entity<EstadoUsuario>();
        estado.HasKey(x => x.IdEstadoUsuario);
        estado.HasIndex(x => x.Codigo).IsUnique();
        estado.HasData(new EstadoUsuario(1, "PENDIENTE"), new EstadoUsuario(2, "ACTIVO"),
            new EstadoUsuario(3, "RECHAZADO"), new EstadoUsuario(4, "SUSPENDIDO"));
        var usuario = m.Entity<Usuario>();
        usuario.HasKey(x => x.IdUsuario);
        usuario.Property(x => x.IdUsuario).ValueGeneratedNever();
        usuario.Property(x => x.UidFirebase).HasMaxLength(128).UseCollation("Latin1_General_100_BIN2");
        usuario.HasIndex(x => x.UidFirebase).IsUnique();
        usuario.Property(x => x.Nombres).HasMaxLength(35);
        usuario.Property(x => x.Apellidos).HasMaxLength(80);
        usuario.HasIndex(x => x.NombreUsuario).IsUnique().HasFilter("[nombre_usuario] IS NOT NULL");
        usuario.Property(x => x.NombreParaMostrar)
            .HasComputedColumnSql("COALESCE([nombre_visible], [nombres] + N' ' + [apellidos])");
        usuario.ToTable(t => t.HasCheckConstraint("CK_USUARIO_NOMBRES",
            "([nombre_visible] IS NOT NULL AND [nombres] IS NULL AND [apellidos] IS NULL) OR " +
            "([nombre_visible] IS NULL AND [nombres] IS NOT NULL AND [apellidos] IS NOT NULL)"));
        usuario.HasOne<EstadoUsuario>().WithMany().HasForeignKey(x => x.IdEstadoUsuario);
        var credencial = m.Entity<CredencialLocal>();
        credencial.HasKey(x => x.Uid);
        credencial.Property(x => x.Uid).HasMaxLength(128).UseCollation("Latin1_General_100_BIN2");
        credencial.Property(x => x.Correo).HasMaxLength(254);
        credencial.Property(x => x.Hash).HasMaxLength(512);
        credencial.HasIndex(x => x.Correo).IsUnique();
        credencial.HasOne<Usuario>().WithOne().HasForeignKey<CredencialLocal>(x => x.Uid)
            .HasPrincipalKey<Usuario>(x => x.UidFirebase);

        var rol = m.Entity<Rol>();
        rol.HasKey(x => x.IdRol);
        rol.HasIndex(x => x.Codigo).IsUnique();
        rol.HasData(new Rol(1, "PROPIETARIO", true));
        var permiso = m.Entity<Permiso>();
        permiso.HasKey(x => x.IdPermiso);
        permiso.HasIndex(x => x.Codigo).IsUnique();
        var permisos = Permisos.Propietario.Select((codigo, i) => new Permiso(i + 1, codigo, true)).ToArray();
        permiso.HasData(permisos);

        var opcion = m.Entity<OpcionMenu>();
        opcion.HasKey(x => x.IdOpcionMenu);
        opcion.HasIndex(x => x.Codigo).IsUnique();
        opcion.HasIndex(x => x.Orden).IsUnique();
        opcion.HasData(Permisos.Menu.Select((o, i) => new OpcionMenu((short)(i + 1), o.Codigo, (short)(i + 1), o.Conexion, true)));
        var entrada = m.Entity<OpcionMenuPermiso>();
        entrada.HasKey(x => new { x.IdOpcionMenu, x.IdPermiso });
        entrada.HasOne<OpcionMenu>().WithMany().HasForeignKey(x => x.IdOpcionMenu);
        entrada.HasOne<Permiso>().WithMany().HasForeignKey(x => x.IdPermiso);
        entrada.HasData(Permisos.Menu.SelectMany((o, i) => o.Entrada.Select(p =>
            new OpcionMenuPermiso((short)(i + 1), permisos.Single(x => x.Codigo == p).IdPermiso))));
        var usuarioRol = m.Entity<UsuarioRol>();
        usuarioRol.HasKey(x => x.IdUsuario);
        usuarioRol.HasOne<Usuario>().WithMany().HasForeignKey(x => x.IdUsuario);
        usuarioRol.HasOne<Rol>().WithMany().HasForeignKey(x => x.IdRol);
        usuarioRol.ToTable(t => t.HasCheckConstraint("CK_USUARIO_ROL_PROPIETARIO",
            "([id_usuario] = 1 AND [id_rol] = 1) OR ([id_usuario] <> 1 AND [id_rol] <> 1)"));
        var rolPermiso = m.Entity<RolPermiso>();
        rolPermiso.HasKey(x => new { x.IdRol, x.IdPermiso });
        rolPermiso.HasOne<Rol>().WithMany().HasForeignKey(x => x.IdRol);
        rolPermiso.HasOne<Permiso>().WithMany().HasForeignKey(x => x.IdPermiso);
        rolPermiso.HasData(permisos.Select(p => new RolPermiso(1, p.IdPermiso)));

        var inicio = m.Entity<InicializacionNegocio>();
        inicio.HasKey(x => x.IdInicializacion);
        inicio.Property(x => x.IdInicializacion).ValueGeneratedNever();
        inicio.HasIndex(x => x.IdUsuarioPropietario).IsUnique();
        inicio.HasIndex(x => x.IdNegocio).IsUnique();
        inicio.HasOne<Usuario>().WithMany().HasForeignKey(x => x.IdUsuarioPropietario);
        inicio.HasOne<Negocio>().WithMany().HasForeignKey(x => x.IdNegocio);
        inicio.ToTable(t => t.HasCheckConstraint("CK_INICIALIZACION_NEGOCIO",
            "id_inicializacion = 1 AND id_usuario_propietario = 1 AND " +
            "((id_negocio IS NULL AND completada_en_utc IS NULL) OR (id_negocio IS NOT NULL AND completada_en_utc IS NOT NULL))"));
        var negocio = m.Entity<Negocio>();
        negocio.HasKey(x => x.IdNegocio);
        negocio.Property(x => x.IdNegocio).ValueGeneratedNever();
        negocio.Property(x => x.Ubicacion).HasColumnType("geography");
        negocio.Property(x => x.DireccionFisica).HasMaxLength(300);
        negocio.Property(x => x.NumCelular).HasMaxLength(9);
        negocio.Property(x => x.Ruc).HasMaxLength(11);
        negocio.ToTable(t => t.HasCheckConstraint("CK_NEGOCIO_UBICACION",
            "id_negocio = 1 AND (ubicacion IS NULL OR " +
            "(ubicacion.STSrid = 4326 AND ubicacion.STGeometryType() = 'Point' AND ubicacion.STIsEmpty() = 0))"));
        var auditoria = m.Entity<Auditoria>();
        auditoria.HasKey(x => x.IdEvento);
        auditoria.HasOne<Usuario>().WithMany().HasForeignKey(x => x.IdUsuario);
        auditoria.HasIndex(x => new { x.FechaHoraUtc, x.IdEvento });

        var categoria = m.Entity<Categoria>();
        categoria.HasKey(x => x.IdCategoria);
        categoria.HasIndex(x => x.Nombre).IsUnique();
        var atributo = m.Entity<Atributo>();
        atributo.HasKey(x => x.IdAtributo);
        atributo.HasIndex(x => x.Nombre).IsUnique();
        atributo.ToTable(t => t.HasCheckConstraint("CK_ATRIBUTO_TIPO", "tipo_dato IN ('CADENA','ENTERO','DECIMAL','BOOLEANO','FECHA')"));
        var definicion = m.Entity<CategoriaAtributo>();
        definicion.HasKey(x => new { x.IdCategoria, x.IdAtributo });
        definicion.HasOne<Categoria>().WithMany().HasForeignKey(x => x.IdCategoria);
        definicion.HasOne<Atributo>().WithMany().HasForeignKey(x => x.IdAtributo);
        var producto = m.Entity<Producto>();
        producto.HasKey(x => x.IdProducto);
        producto.HasAlternateKey(x => new { x.IdProducto, x.IdCategoria });
        producto.Property(x => x.Sku).UseCollation("Latin1_General_100_CI_AS");
        producto.HasIndex(x => x.Sku).IsUnique();
        producto.Property(x => x.PrecioVenta).HasPrecision(18, 2);
        producto.Property(x => x.UnidadMedida).HasMaxLength(3).HasDefaultValue("NIU");
        producto.Property(x => x.CodigoAfectacionIgv).HasMaxLength(2).HasDefaultValue("10");
        producto.HasOne<Categoria>().WithMany().HasForeignKey(x => x.IdCategoria);
        producto.ToTable(t => t.HasCheckConstraint("CK_PRODUCTO_VALORES",
            "precio_venta >= 0 AND stock_actual >= 0 AND stock_minimo >= 0 AND revision_stock >= 0 AND LEN(LTRIM(sku)) > 0"));
        var valor = m.Entity<ProductoAtributo>();
        valor.HasKey(x => new { x.IdProducto, x.IdAtributo });
        valor.HasOne<Producto>().WithMany().HasForeignKey(x => new { x.IdProducto, x.IdCategoria })
            .HasPrincipalKey(x => new { x.IdProducto, x.IdCategoria });
        valor.HasOne<CategoriaAtributo>().WithMany().HasForeignKey(x => new { x.IdCategoria, x.IdAtributo });
        valor.Property(x => x.Valor).HasMaxLength(500);
        var imagen = m.Entity<ProductoImagen>();
        imagen.HasKey(x => x.IdImagen);
        imagen.HasIndex(x => x.IdCarga).IsUnique();
        imagen.HasIndex(x => x.ReferenciaStorage).IsUnique();
        imagen.Property(x => x.ReferenciaStorage).HasMaxLength(850);
        imagen.HasOne<Producto>().WithMany().HasForeignKey(x => x.IdProducto);
        imagen.HasOne<Usuario>().WithMany().HasForeignKey(x => x.IdUsuarioCarga);
        imagen.ToTable(t => t.HasCheckConstraint("CK_PRODUCTO_IMAGEN_ESTADO",
            "estado IN ('CARGA_PENDIENTE','CONFIRMADA','RETIRO_PENDIENTE','RETIRADA','ABANDONADA')"));

        var concepto = m.Entity<ConceptoKardex>();
        concepto.HasKey(x => x.IdConceptoKardex);
        concepto.HasIndex(x => x.Codigo).IsUnique();
        concepto.ToTable(t => t.HasCheckConstraint("CK_CONCEPTO_TIPO", "tipo_movimiento IN ('ENTRADA','SALIDA')"));
        concepto.HasData(Permisos.Conceptos.Select((c, i) =>
            new ConceptoKardex((short)(i + 1), c.Codigo, c.Entrada ? "ENTRADA" : "SALIDA", true)
            { RequiereDetalleVenta = c.Codigo == "SALIDA_VENTA" }));
        var operacion = m.Entity<OperacionMovil>();
        operacion.HasKey(x => x.IdOperacionMovil);
        operacion.Property(x => x.IdOperacionMovil).ValueGeneratedNever();
        operacion.Property(x => x.HuellaSolicitud).HasMaxLength(64).IsUnicode(false);
        var kardex = m.Entity<Movimiento>();
        kardex.HasKey(x => x.IdKardex);
        kardex.HasAlternateKey(x => new { x.IdKardex, x.IdProducto });
        kardex.HasIndex(x => x.IdKardexReferencia).IsUnique().HasFilter("[id_kardex_referencia] IS NOT NULL");
        kardex.HasIndex(x => new { x.IdProducto, x.FechaHoraUtc, x.IdKardex });
        kardex.HasIndex(x => new { x.IdUsuario, x.FechaHoraUtc, x.IdKardex });
        kardex.HasOne<Producto>().WithMany().HasForeignKey(x => x.IdProducto);
        kardex.HasOne<Usuario>().WithMany().HasForeignKey(x => x.IdUsuario);
        kardex.HasOne<ConceptoKardex>().WithMany().HasForeignKey(x => x.IdConceptoKardex);
        kardex.HasOne<OperacionMovil>().WithOne().HasForeignKey<Movimiento>(x => x.IdOperacionMovil);
        kardex.HasOne<Movimiento>().WithMany().HasForeignKey(x => new { x.IdKardexReferencia, x.IdProducto })
            .HasPrincipalKey(x => new { x.IdKardex, x.IdProducto });
        kardex.HasOne<DetalleVenta>().WithMany().HasForeignKey(x => new { x.IdDetalleVenta, x.IdProducto })
            .HasPrincipalKey(x => new { x.IdDetalleVenta, x.IdProducto });
        kardex.Property(x => x.Motivo).HasMaxLength(500);
        kardex.ToTable(t => t.HasCheckConstraint("CK_KARDEX_VALORES",
            "cantidad > 0 AND stock_resultante >= 0 AND revision_stock_resultante > 0 AND " +
            "(id_concepto_kardex NOT IN (5,6) OR (motivo IS NOT NULL AND LEN(LTRIM(motivo)) > 0)) AND " +
            "(id_kardex_referencia IS NULL OR (id_kardex_referencia <> id_kardex AND id_concepto_kardex IN (5,6)))"));

        ConfigurarVentas(m);
        ConfigurarBoletas(m);
        var pdf = m.Entity<ReportePdf>();
        pdf.HasKey(x => x.IdReportePdf);
        pdf.HasOne<Usuario>().WithMany().HasForeignKey(x => x.IdUsuario);
        pdf.HasIndex(x => x.IdSolicitud).IsUnique();
        pdf.HasIndex(x => x.ReferenciaStorage).IsUnique();
        pdf.Property(x => x.ReferenciaStorage).HasMaxLength(850);
        pdf.Property(x => x.FiltrosJson).HasColumnType("nvarchar(max)");
        pdf.ToTable(t => t.HasCheckConstraint("CK_REPORTE_PDF_ESTADO",
            "tipo_reporte IN ('STOCK','MOVIMIENTOS') AND ISJSON(filtros_json) = 1 AND " +
            "((estado IN ('PENDIENTE','ERROR') AND generado_en_utc IS NULL) OR " +
            "(estado = 'DISPONIBLE' AND generado_en_utc IS NOT NULL))"));

        foreach (var entity in m.Model.GetEntityTypes())
        {
            entity.SetTableName(entity.ClrType == typeof(Movimiento) ? "KARDEX" : Snake(entity.ClrType.Name).ToUpperInvariant());
            foreach (var property in entity.GetProperties())
            {
                property.SetColumnName(Snake(property.Name));
                if (property.ClrType == typeof(string) && property.GetMaxLength() is null && property.GetColumnType() != "nvarchar(max)")
                    property.SetMaxLength(150);
            }
            foreach (var fk in entity.GetForeignKeys())
                fk.DeleteBehavior = DeleteBehavior.NoAction;
        }
    }

    private static void ConfigurarVentas(ModelBuilder m)
    {
        var pago = m.Entity<MetodoPago>();
        pago.HasKey(x => x.IdMetodoPago);
        pago.HasIndex(x => x.Nombre).IsUnique();
        pago.HasIndex(x => x.Descripcion).IsUnique();
        pago.HasData(new MetodoPago(1, "Efectivo", null, true), new MetodoPago(2, "Tarjeta", null, true),
            new MetodoPago(3, "Transferencia", null, true));
        var tipo = m.Entity<TipoDocumento>();
        tipo.HasKey(x => x.IdTipoDocumento);
        tipo.HasIndex(x => x.CodigoSunat).IsUnique();
        tipo.HasIndex(x => x.Nombre).IsUnique();
        tipo.HasIndex(x => x.Abreviatura).IsUnique();
        tipo.HasIndex(x => x.Descripcion).IsUnique();
        tipo.HasData(new TipoDocumento(1, "1", "Documento nacional de identidad", "DNI", null, true),
            new TipoDocumento(2, "6", "Registro único de contribuyentes", "RUC", null, true));
        m.Entity<Cliente>().HasKey(x => x.IdCliente);
        var documento = m.Entity<ClienteDocumento>();
        documento.HasKey(x => x.IdClienteDocumento);
        documento.HasIndex(x => new { x.IdTipoDocumento, x.NumeroDocumento }).IsUnique();
        documento.HasOne<Cliente>().WithMany().HasForeignKey(x => x.IdCliente);
        documento.HasOne<TipoDocumento>().WithMany().HasForeignKey(x => x.IdTipoDocumento);
        var venta = m.Entity<Venta>();
        venta.HasKey(x => x.IdVenta);
        venta.HasIndex(x => x.ClaveIdempotencia).IsUnique();
        venta.HasIndex(x => new { x.IdUsuario, x.IdVenta });
        venta.HasOne<Usuario>().WithMany().HasForeignKey(x => x.IdUsuario);
        venta.HasOne<MetodoPago>().WithMany().HasForeignKey(x => x.IdMetodoPago);
        venta.HasOne<ClienteDocumento>().WithMany().HasForeignKey(x => x.IdClienteDocumento);
        venta.Property(x => x.HuellaSolicitud).IsUnicode(false).HasMaxLength(64);
        venta.Property(x => x.Total).HasPrecision(18, 2);
        venta.Property(x => x.EstadoVenta).HasMaxLength(12);
        venta.ToTable(t => t.HasCheckConstraint("CK_VENTA_ESTADO",
            "total >= 0 AND ((estado_venta = 'REGISTRADA' AND fecha_hora_anulacion IS NULL) OR " +
            "(estado_venta = 'ANULADA' AND fecha_hora_anulacion IS NOT NULL))"));
        var detalle = m.Entity<DetalleVenta>();
        detalle.HasKey(x => x.IdDetalleVenta);
        detalle.HasAlternateKey(x => new { x.IdDetalleVenta, x.IdVenta });
        detalle.HasIndex(x => new { x.IdVenta, x.IdProducto }).IsUnique();
        detalle.HasOne<Venta>().WithMany().HasForeignKey(x => x.IdVenta);
        detalle.HasOne<Producto>().WithMany().HasForeignKey(x => x.IdProducto);
        detalle.Property(x => x.PrecioUnitarioVenta).HasPrecision(18, 2);
        detalle.Property(x => x.Subtotal).HasPrecision(18, 2);
        detalle.ToTable(t => t.HasCheckConstraint("CK_DETALLE_VENTA_IMPORTES",
            "cantidad > 0 AND precio_unitario_venta >= 0 AND subtotal = cantidad * precio_unitario_venta"));
    }

    private static string Snake(string name) => Regex.Replace(name, "(?<!^)[A-Z]", "_$0").ToLowerInvariant();

    private static void ConfigurarBoletas(ModelBuilder m)
    {
        var serie = m.Entity<SerieComprobante>();
        serie.HasKey(x => x.IdSerieComprobante);
        serie.HasOne<Negocio>().WithMany().HasForeignKey(x => x.IdNegocio);
        serie.HasIndex(x => new { x.IdNegocio, x.AmbienteSunat, x.Serie }).IsUnique();
        serie.Property(x => x.Serie).HasMaxLength(4);
        serie.Property(x => x.AmbienteSunat).HasMaxLength(10);
        serie.ToTable(t => t.HasCheckConstraint("CK_SERIE_COMPROBANTE_VALORES",
            "ambiente_sunat IN ('BETA','PRODUCCION') AND ultimo_correlativo >= 0"));
        var boleta = m.Entity<BoletaVenta>();
        boleta.HasKey(x => x.IdBoletaVenta);
        boleta.HasAlternateKey(x => new { x.IdBoletaVenta, x.IdVenta });
        boleta.HasOne<Venta>().WithMany().HasForeignKey(x => x.IdVenta);
        boleta.HasOne<SerieComprobante>().WithMany().HasForeignKey(x => x.IdSerieComprobante);
        boleta.HasIndex(x => new { x.IdSerieComprobante, x.Correlativo }).IsUnique();
        boleta.HasIndex(x => x.IdVenta).IsUnique().HasFilter("[estado_comprobante] <> N'RECHAZADO'");
        boleta.Property(x => x.Total).HasPrecision(18, 2);
        boleta.Property(x => x.SubtotalGravado).HasPrecision(18, 2);
        boleta.Property(x => x.MontoIgv).HasPrecision(18, 2);
        boleta.Property(x => x.RucNegocio).HasMaxLength(11);
        boleta.Property(x => x.DireccionNegocio).HasMaxLength(300);
        boleta.ToTable(t => t.HasCheckConstraint("CK_BOLETA_VENTA_ESTADO",
            "correlativo > 0 AND total = subtotal_gravado + monto_igv AND estado_comprobante IN " +
            "('PENDIENTE_ENVIO','ENVIADO','ACEPTADO','RECHAZADO','ERROR_ENVIO','CONFIRMACION_PENDIENTE','ANULADO')"));
        var detalle = m.Entity<DetalleBoletaVenta>();
        detalle.HasKey(x => x.IdDetalleBoletaVenta);
        detalle.HasIndex(x => new { x.IdBoletaVenta, x.IdDetalleVenta }).IsUnique();
        detalle.HasOne<BoletaVenta>().WithMany().HasForeignKey(x => new { x.IdBoletaVenta, x.IdVenta })
            .HasPrincipalKey(x => new { x.IdBoletaVenta, x.IdVenta });
        detalle.HasOne<DetalleVenta>().WithMany().HasForeignKey(x => new { x.IdDetalleVenta, x.IdVenta })
            .HasPrincipalKey(x => new { x.IdDetalleVenta, x.IdVenta });
        detalle.Property(x => x.Cantidad).HasPrecision(18, 3);
        detalle.Property(x => x.ValorUnitario).HasPrecision(24, 8);
        detalle.Property(x => x.PrecioUnitario).HasPrecision(18, 2);
        detalle.Property(x => x.PorcentajeIgvAplicado).HasPrecision(5, 2);
        detalle.Property(x => x.MontoIgv).HasPrecision(18, 2);
        detalle.Property(x => x.SubtotalGravado).HasPrecision(18, 2);
        detalle.Property(x => x.TotalLinea).HasPrecision(18, 2);
    }
}

namespace Inventario.Application;

public static class Permisos
{
    public const string Catalogo = "CATALOGO.CONSULTAR";
    public const string Stock = "INVENTARIO.CONSULTAR_STOCK";
    public const string Propio = "KARDEX.CONSULTAR_PROPIO";
    public const string Todos = "KARDEX.CONSULTAR_TODOS";
    public const string Negocio = "NEGOCIO.CONSULTAR";
    public const string Configurar = "NEGOCIO.CONFIGURAR_INICIAL";
    public const string Ajuste = "INVENTARIO.REGISTRAR_AJUSTE";
    public const string Compensar = "INVENTARIO.COMPENSAR_MOVIMIENTO";
    public const string Venta = "VENTAS.REGISTRAR_SALIDA";

    private static readonly string[] Base = [Catalogo, Stock, Propio, Negocio, "PREFERENCIAS.EDITAR_LOCALES"];
    private static readonly string[] Almacen = [.. Base, "PRODUCTO.CREAR", "PRODUCTO.EDITAR", "PRODUCTO.CAMBIAR_ESTADO",
        "CATEGORIA.CREAR", "CATEGORIA.EDITAR", "CATEGORIA.CAMBIAR_ESTADO", "ATRIBUTO.CREAR", "ATRIBUTO.EDITAR",
        "CATEGORIA.ASIGNAR_ATRIBUTO", "CATEGORIA.RETIRAR_ATRIBUTO", "IMAGEN.CONSULTAR", "IMAGEN.CARGAR", "IMAGEN.RETIRAR",
        Todos, "INVENTARIO.REGISTRAR_ENTRADA_INICIAL", "INVENTARIO.REGISTRAR_ABASTECIMIENTO",
        "INVENTARIO.REGISTRAR_SALIDA_ALMACEN", Ajuste, Compensar];
    private static readonly string[] Administrador = [.. Almacen, Venta, "DASHBOARD.CONSULTAR",
        "REPORTES.CONSULTAR_STOCK", "REPORTES.CONSULTAR_MOVIMIENTOS", "AUDITORIA.CONSULTAR"];
    public static readonly string[] Propietario = [.. Administrador, "USUARIOS.CONSULTAR", "USUARIOS.APROBAR",
        "USUARIOS.RECHAZAR", "USUARIOS.ASIGNAR_ROL", "USUARIOS.SUSPENDER", "USUARIOS.REACTIVAR", "NEGOCIO.EDITAR", Configurar];
    public static readonly string[] Delegables = Propietario.Where(p => p != Configurar).ToArray();

    public static readonly IReadOnlyDictionary<string, string[]> Trabajadores = new Dictionary<string, string[]>
    {
        ["ADMINISTRADOR"] = Administrador,
        ["JEFE_ALMACEN"] = Almacen,
        ["VENDEDOR"] = [.. Base, Venta]
    };

    public static readonly (string Codigo, bool Conexion, string[] Entrada)[] Menu =
    [
        ("DASHBOARD", true, ["DASHBOARD.CONSULTAR"]),
        ("VENTAS", false, [Venta]),
        ("INVENTARIO", false, [Catalogo]),
        ("REPORTES", true, ["REPORTES.CONSULTAR_STOCK", "REPORTES.CONSULTAR_MOVIMIENTOS"]),
        ("USUARIOS", true, ["USUARIOS.CONSULTAR"]),
        ("AUDITORIA", true, ["AUDITORIA.CONSULTAR"]),
        ("CONFIGURACION", false, ["PREFERENCIAS.EDITAR_LOCALES", Negocio])
    ];

    public static readonly (string Codigo, bool Entrada, string Permiso)[] Conceptos =
    [
        ("ENTRADA_INICIAL", true, "INVENTARIO.REGISTRAR_ENTRADA_INICIAL"),
        ("ENTRADA_ABASTECIMIENTO", true, "INVENTARIO.REGISTRAR_ABASTECIMIENTO"),
        ("SALIDA_ALMACEN", false, "INVENTARIO.REGISTRAR_SALIDA_ALMACEN"),
        ("SALIDA_VENTA", false, Venta),
        ("AJUSTE_POSITIVO", true, Ajuste),
        ("AJUSTE_NEGATIVO", false, Ajuste)
    ];

    public static bool SeleccionValida(string rol, string[] seleccion)
    {
        if (rol == "PROPIETARIO" || !System.Text.RegularExpressions.Regex.IsMatch(rol,
                @"\A(?=.{3,35}\z)[A-ZÁÉÍÓÚÜÑ0-9]+(?: [A-ZÁÉÍÓÚÜÑ0-9]+)?\z")
            || seleccion.Length == 0 || seleccion.Distinct().Count() != seleccion.Length ||
            seleccion.Except(Delegables).Any()) return false;
        var permisos = seleccion.ToHashSet();
        return seleccion.All(p =>
            (!(Almacen.Contains(p) && !Base.Contains(p) || p is Stock or Propio) || permisos.Contains(Catalogo)) &&
            (!(Conceptos.Any(c => c.Permiso == p) || p == Compensar || p == "REPORTES.CONSULTAR_STOCK") ||
                permisos.Contains(Stock)) &&
            (p != Compensar || permisos.Contains(Ajuste) && permisos.Contains(Todos)) &&
            (p != "NEGOCIO.EDITAR" || permisos.Contains(Negocio)) &&
            (!p.StartsWith("USUARIOS.", StringComparison.Ordinal) || permisos.Contains("USUARIOS.CONSULTAR")));
    }
}

namespace Inventario.Domain;

public static class Kardex
{
    public static int? CalcularSaldo(int stock, int cantidad, bool entrada)
    {
        var saldo = (long)stock + (entrada ? cantidad : -(long)cantidad);
        return cantidad > 0 && saldo is >= 0 and <= int.MaxValue ? (int)saldo : null;
    }
}

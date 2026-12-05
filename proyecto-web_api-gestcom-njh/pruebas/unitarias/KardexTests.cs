using Inventario.Domain;
using Xunit;

public class KardexTests
{
    [Theory]
    [InlineData(5, 3, false, 2)]
    [InlineData(5, 5, false, 0)]
    [InlineData(5, 6, false, null)]
    [InlineData(int.MaxValue, 1, true, null)]
    [InlineData(5, 0, true, null)]
    public void SaldoRespetaLimites(int stock, int cantidad, bool entrada, int? esperado)
        => Assert.Equal(esperado, Kardex.CalcularSaldo(stock, cantidad, entrada));
}

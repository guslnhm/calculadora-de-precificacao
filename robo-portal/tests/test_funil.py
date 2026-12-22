from robo.funil import ler_funil, periodo_aplicado

# Texto no formato da página do Portal (números fictícios).
PAGINA = """Desempenho
Vendas
Cardápio
Conversão do cardápio
Concorrência
Sua loja
No período analisado, a conversão do seu cardápio ficou
+1.860% acima em comparação ao período anterior
Visitas
230
visitaram seu cardápio
-28,31% abaixo
100%
Visualizações
180
visualizaram algum item
+100% acima
84,03%
e 30,12% o período anterior
Sacola
70
adicionaram itens na sacola
+200% acima
32,77%
e 7,83% o período anterior
Revisão
65
revisaram o pedido
+236,36% acima
31,09%
e 6,63% o período anterior
Concluídos
27
concluíram o pedido
+1.300% acima
Conferir pedidos
11,74%
e 0,6% o período anterior
Mais detalhes sobre este gráfico
Itens do cardápio
Visitas
33% pediram
18
10/12 a 16/12
Filtros"""


def test_le_o_funil():
    f = ler_funil(PAGINA)
    assert f is not None
    assert (f.visitas, f.visualizacoes, f.sacola, f.revisao, f.concluidos) == (230, 180, 70, 65, 27)
    assert f.conversao == 0.1174


def test_milhares_e_conversao_calculada():
    texto = PAGINA.replace("\n230\n", "\n1.234\n").replace("11,74%\n", "")
    f = ler_funil(texto)
    assert f.visitas == 1234
    # sem o % do Portal, calcula concluídos ÷ visitas
    assert f.conversao == round(27 / 1234, 4)


def test_sem_bloco():
    assert ler_funil("Desempenho\nVendas\nNada aqui") is None


def test_periodo():
    assert periodo_aplicado(PAGINA) == "10/12 a 16/12"

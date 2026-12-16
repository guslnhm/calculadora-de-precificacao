package com.precificacao.precificacao.lojaifood;

import com.precificacao.precificacao.reajuste.NomesParecidos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sugere, pelo nome, a qual loja da calculadora cada unidade do iFood pertence.
 * A loja da calculadora costuma ter o nome da marca ("Bravo Hamburgueria") e a unidade do iFood, marca + bairro
 * ("Bravo Hamburgueria - 103 Sul"): se todas as palavras da marca estão na unidade, é forte candidata.
 * Cada unidade vai para a loja de nota mais alta (≥ {@link #MINIMO}).
 */
public final class SugestaoLojas {

    public static final double MINIMO = 0.7;

    private SugestaoLojas() {
    }

    public record Loja(long id, String nome) {
    }

    public record Unidade(String merchantId, String nome) {
    }

    /** Nota de 0 a 1 de a unidade do iFood ser da loja da calculadora. */
    public static double nota(String loja, String unidade) {
        Set<String> tl = tokens(loja);
        Set<String> tu = tokens(unidade);
        if (tl.isEmpty() || tu.isEmpty()) {
            return 0;
        }
        if (tl.equals(tu)) {
            return 1.0;
        }
        int cobertas = 0;
        for (String t : tl) {
            if (tu.stream().anyMatch(u -> parecida(t, u))) {
                cobertas++;
            }
        }
        double outra = Math.max(NomesParecidos.semelhanca(loja, unidade), NomesParecidos.semelhanca(loja, marca(unidade)));
        if (cobertas == tl.size()) {
            // todas as palavras da loja estão na unidade; quanto menos palavras sobrando, melhor
            return Math.max(outra, Math.min(0.99, 0.9 + 0.1 * tl.size() / tu.size()));
        }
        return outra;
    }

    /** merchantId → [lojaId, nota] da melhor loja, só para as unidades com nota ≥ MINIMO. */
    public static Map<String, double[]> sugerir(List<Loja> lojas, List<Unidade> unidades) {
        Map<String, double[]> out = new HashMap<>();
        for (Unidade u : unidades) {
            double melhor = 0;
            long id = -1;
            for (Loja l : lojas) {
                double n = nota(l.nome(), u.nome());
                if (n > melhor) {
                    melhor = n;
                    id = l.id();
                }
            }
            if (id >= 0 && melhor >= MINIMO) {
                out.put(u.merchantId(), new double[]{id, melhor});
            }
        }
        return out;
    }

    /** "Bravo Hamburgueria - 103 Sul" → "Bravo Hamburgueria" (o nome antes do " - " ou " | "). */
    public static String marca(String unidade) {
        if (unidade == null) {
            return "";
        }
        String s = unidade.replaceAll("[\\p{So}\\p{Cn}]", "").strip();
        for (String sep : new String[]{" - ", " -", "- ", " | "}) {
            int i = s.indexOf(sep);
            if (i > 0) {
                return s.substring(0, i).strip();
            }
        }
        return s;
    }

    private static Set<String> tokens(String nome) {
        String n = NomesParecidos.normalizar(nome);
        return n.isEmpty() ? Set.of() : new LinkedHashSet<>(Arrays.asList(n.split(" ")));
    }

    /** Mesma palavra, ou plural/variação curta (burguer/burguers), para palavras de 5+ letras. */
    private static boolean parecida(String a, String b) {
        if (a.equals(b)) {
            return true;
        }
        return a.length() >= 5 && b.length() >= 5 && Math.abs(a.length() - b.length()) <= 2
                && (a.startsWith(b) || b.startsWith(a));
    }

}

package org.charky.aurora.features.chat;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatGamesTest {
    @Test
    void sumsAreWorkedOutTimesFirst() {
        for (int i = 0; i < 200; i++) {
            ChatGames.Sum sum = ChatGames.Sum.random(ThreadLocalRandom.current());
            String[] parts = sum.text().split(" ");
            int a = Integer.parseInt(parts[0]), b = Integer.parseInt(parts[2]), c = Integer.parseInt(parts[4]);
            int expected = switch (parts[1] + parts[3]) {
                case "+×" -> a + b * c;
                case "×-" -> a * b - c;
                case "+-" -> a + b - c;
                case "×+" -> a * b + c;
                default -> throw new AssertionError(sum.text());
            };
            assertEquals(expected, sum.value(), sum.text());
        }
    }

    @Test
    void aScrambleHasTheSameLettersButIsNeverTheWord() {
        for (int i = 0; i < 50; i++) {
            String scrambled = ChatGames.scramble("netherite", ThreadLocalRandom.current());
            assertNotEquals("netherite", scrambled);
            assertEquals(sorted("netherite"), sorted(scrambled));
        }
    }

    @Test
    void flagsAreDrawnAcrossOrDown() {
        List<String> across = ChatGames.flagLines("h|#000000|#DD0000|#FFCE00");
        assertEquals(3, across.size());
        assertTrue(across.getFirst().startsWith("<#000000>"));
        List<String> down = ChatGames.flagLines("v|#0055A4|#FFFFFF|#EF4135");
        assertEquals(3, down.size());
        assertEquals("<#0055A4>███<#FFFFFF>███<#EF4135>███", down.getFirst());
    }

    @Test
    void answersIgnoreCaseAndExtraSpaces() {
        assertEquals("sierra leone", ChatGames.normalise("  Sierra   Leone "));
    }

    private static String sorted(String word) {
        char[] letters = word.toCharArray();
        java.util.Arrays.sort(letters);
        return new String(letters);
    }
}

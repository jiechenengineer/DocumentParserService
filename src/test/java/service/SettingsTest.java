package service;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SettingsTest {
    private Settings settings(int concurrency,int waiting,List<Integer> weights) {
        return new Settings("http://docling","http://ollama","model",100,concurrency,waiting,
            5,5,1,90,70,90,80,new BigDecimal("0.01"),weights);
    }
    @Test void rejectsInvalidConcurrency() {
        assertThrows(IllegalArgumentException.class,()->settings(0,0,List.of(10,25,10,10,15,30)));
        assertThrows(IllegalArgumentException.class,()->settings(1,-1,List.of(10,25,10,10,15,30)));
    }
    @Test void rejectsInvalidWeights() {
        assertThrows(IllegalArgumentException.class,()->settings(1,0,List.of(100)));
        assertThrows(IllegalArgumentException.class,()->settings(1,0,List.of(10,25,10,10,15,29)));
        assertThrows(IllegalArgumentException.class,()->settings(1,0,List.of(-1,26,10,10,15,40)));
    }
}

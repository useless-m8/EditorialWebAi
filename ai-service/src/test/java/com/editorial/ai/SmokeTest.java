package com.editorial.ai;

import ai.djl.ndarray.NDManager;
import org.junit.jupiter.api.Test;

public class SmokeTest {

    @Test
    void smokeTest() {
        try (NDManager m = NDManager.newBaseManager()) {
            return;
        }
    }
}

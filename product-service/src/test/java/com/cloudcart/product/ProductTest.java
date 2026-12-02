package com.cloudcart.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cloudcart.product.domain.Product;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ProductTest {

    private final Product product = new Product("Pen", null, "Office", new BigDecimal("10.00"), 5, null);

    @Test
    void stockCanBeDecreasedAndIncreased() {
        product.decreaseStock(3);
        assertThat(product.getStock()).isEqualTo(2);
        product.increaseStock(4);
        assertThat(product.getStock()).isEqualTo(6);
    }

    @Test
    void cannotOversellOrUseInvalidQuantities() {
        assertThatThrownBy(() -> product.decreaseStock(6)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> product.decreaseStock(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> product.increaseStock(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(product.getStock()).isEqualTo(5);
    }
}

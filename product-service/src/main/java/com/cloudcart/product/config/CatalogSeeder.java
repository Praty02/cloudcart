package com.cloudcart.product.config;

import com.cloudcart.product.domain.Product;
import com.cloudcart.product.repository.ProductRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Loads a demo catalogue on first start so the storefront is not empty. */
@Component
@ConditionalOnProperty(name = "cloudcart.seed-catalog", havingValue = "true", matchIfMissing = true)
public class CatalogSeeder implements CommandLineRunner {

    private final ProductRepository products;

    public CatalogSeeder(ProductRepository products) {
        this.products = products;
    }

    @Override
    public void run(String... args) {
        if (products.count() > 0) {
            return;
        }
        products.saveAll(List.of(
                p("Mechanical Keyboard", "Hot-swappable switches, RGB backlight", "Electronics", "3499.00", 40),
                p("Wireless Mouse", "Ergonomic, 2.4 GHz + Bluetooth, 70-day battery", "Electronics", "1299.00", 75),
                p("27\" 4K Monitor", "IPS panel, USB-C 65 W power delivery", "Electronics", "24999.00", 12),
                p("Noise-Cancelling Headphones", "Active noise cancellation, 30 h battery", "Electronics",
                        "7999.00", 25),
                p("Clean Code", "Robert C. Martin: a handbook of agile software craftsmanship", "Books",
                        "549.00", 60),
                p("Designing Data-Intensive Applications", "Martin Kleppmann", "Books", "899.00", 35),
                p("System Design Interview", "Alex Xu: an insider's guide", "Books", "649.00", 50),
                p("Standing Desk", "Electric height adjustment, memory presets", "Furniture", "18999.00", 8),
                p("Ergonomic Chair", "Lumbar support, 4D armrests, mesh back", "Furniture", "12499.00", 15),
                p("Laptop Backpack", "Water-resistant, fits 16\" laptops", "Accessories", "1799.00", 90),
                p("USB-C Hub", "7-in-1: HDMI 4K, SD card, 100 W PD", "Accessories", "2199.00", 0),
                p("Coffee Mug", "\"It works on my machine\" ceramic mug", "Accessories", "349.00", 200)));
    }

    private static Product p(String name, String description, String category, String price, int stock) {
        return new Product(name, description, category, new BigDecimal(price), stock, null);
    }
}

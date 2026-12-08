package lt.eldoria.fronts;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class Product {
    private final String id;
    private final String name;
    private final String material;
    private final int amount;
    private final double defaultPrice;
    private final boolean sell;
    private final String kind;
    private final String description;
}
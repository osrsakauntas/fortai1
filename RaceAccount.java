package lt.eldoria.fronts;

import lombok.Getter;
import lombok.Setter;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public final class RaceAccount {
    private double balance;
    private long lastSupply;
    private boolean contractBoost;
    private final List<ItemStack> arsenal = new ArrayList<>();
}
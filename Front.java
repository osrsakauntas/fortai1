package lt.eldoria.fronts;

import lombok.Getter;
import lombok.Setter;
import org.bukkit.Location;

import java.util.UUID;

@Getter
@Setter
public final class Front {
    private final FrontType type;
    private Location pos1;
    private Location pos2;
    private Location capturePos1;
    private Location capturePos2;
    private Location npcLocation;
    private UUID npcId;
    private String owner;
    private long expiresAt;
    private long completedContractWindow = -1;
    private String capturing;
    private int progress;
    private int absentSeconds;
    private boolean capturePaused;
    private boolean enabled = true;
    private boolean brewingUnlocked;
    private boolean enchantingUnlocked;

    public Front(FrontType type) {
        this.type = type;
    }

    public boolean hasRegion() {
        return pos1 != null && pos2 != null && pos1.getWorld() != null
                && pos1.getWorld().equals(pos2.getWorld());
    }

    public boolean contains(Location location) {
        if (!hasRegion() || location == null || !pos1.getWorld().equals(location.getWorld())) return false;
        return location.getBlockX() >= Math.min(pos1.getBlockX(), pos2.getBlockX())
                && location.getBlockX() <= Math.max(pos1.getBlockX(), pos2.getBlockX())
                && location.getBlockY() >= Math.min(pos1.getBlockY(), pos2.getBlockY())
                && location.getBlockY() <= Math.max(pos1.getBlockY(), pos2.getBlockY())
                && location.getBlockZ() >= Math.min(pos1.getBlockZ(), pos2.getBlockZ())
                && location.getBlockZ() <= Math.max(pos1.getBlockZ(), pos2.getBlockZ());
    }

    public boolean hasCaptureRegion() {
        return capturePos1 != null && capturePos2 != null
                && contains(capturePos1) && contains(capturePos2);
    }

    public boolean captureContains(Location location) {
        if (!hasCaptureRegion() || location == null || !capturePos1.getWorld().equals(location.getWorld())) return false;
        return location.getBlockX() >= Math.min(capturePos1.getBlockX(), capturePos2.getBlockX())
                && location.getBlockX() <= Math.max(capturePos1.getBlockX(), capturePos2.getBlockX())
                && location.getBlockY() >= Math.min(capturePos1.getBlockY(), capturePos2.getBlockY())
                && location.getBlockY() <= Math.max(capturePos1.getBlockY(), capturePos2.getBlockY())
                && location.getBlockZ() >= Math.min(capturePos1.getBlockZ(), capturePos2.getBlockZ())
                && location.getBlockZ() <= Math.max(capturePos1.getBlockZ(), capturePos2.getBlockZ());
    }

    public boolean overlaps(Front other) {
        if (!hasRegion() || !other.hasRegion() || !pos1.getWorld().equals(other.pos1.getWorld())) return false;
        return Math.min(pos1.getBlockX(), pos2.getBlockX()) <= Math.max(other.pos1.getBlockX(), other.pos2.getBlockX())
                && Math.max(pos1.getBlockX(), pos2.getBlockX()) >= Math.min(other.pos1.getBlockX(), other.pos2.getBlockX())
                && Math.min(pos1.getBlockY(), pos2.getBlockY()) <= Math.max(other.pos1.getBlockY(), other.pos2.getBlockY())
                && Math.max(pos1.getBlockY(), pos2.getBlockY()) >= Math.min(other.pos1.getBlockY(), other.pos2.getBlockY())
                && Math.min(pos1.getBlockZ(), pos2.getBlockZ()) <= Math.max(other.pos1.getBlockZ(), other.pos2.getBlockZ())
                && Math.max(pos1.getBlockZ(), pos2.getBlockZ()) >= Math.min(other.pos1.getBlockZ(), other.pos2.getBlockZ());
    }

    public boolean ready() {
        return enabled && hasCaptureRegion() && contains(npcLocation);
    }

    public void stopCapture() {
        capturing = null;
        progress = 0;
        absentSeconds = 0;
        capturePaused = false;
    }
}
package sscextras.entities.cart;

/** Fixed vehicle variants; inventories and equipment stay on the placed cart. */
public enum CartKind {
    HAULING("hauling_cart", "cargo_cart", 135, 0, .16, 2.5f, 2.1f),
    PASSENGER("passenger_cart", "wagon_cart", 0, 4, .16, 2.8f, 3.15f),
    HARVESTER("harvester_cart", "harvester_cart", 54, 0, .18, 2.25f, 2.0f),
    SEEDER("seeder_cart", "seeder_cart", 27, 0, .14, 2.25f, 2.0f),
    HARVESTER_SEEDER("harvester_seeder_cart", "harvester_seeder_cart", 81, 0, .20, 4.1f, 2.0f);

    public final String id, model;
    public final int slots, passengers;
    public final double drag;
    public final float length, height;
    CartKind(String id, String model, int slots, int passengers, double drag, float length, float height) {
        this.id=id; this.model=model; this.slots=slots; this.passengers=passengers;
        this.drag=drag; this.length=length; this.height=height;
    }
    public boolean harvests() { return this==HARVESTER || this==HARVESTER_SEEDER; }
    public boolean plants() { return this==SEEDER || this==HARVESTER_SEEDER; }
}

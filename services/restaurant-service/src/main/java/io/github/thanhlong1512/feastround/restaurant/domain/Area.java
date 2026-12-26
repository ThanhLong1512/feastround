package io.github.thanhlong1512.feastround.restaurant.domain;

import java.util.Objects;
import java.util.UUID;

/** A part of the floor a party can ask for when booking, with the restaurant's own name for it. */
public record Area(UUID id, AreaType type, String name) {

    public Area {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(name, "name");
    }
}

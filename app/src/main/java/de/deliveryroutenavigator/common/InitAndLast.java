package de.deliveryroutenavigator.common;

import java.util.List;

public record InitAndLast<T>(List<T> init, T last) {
}

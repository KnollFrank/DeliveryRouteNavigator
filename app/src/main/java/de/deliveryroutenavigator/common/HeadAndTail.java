package de.deliveryroutenavigator.common;

import java.util.List;

public record HeadAndTail<T>(T head, List<T> tail) {
}

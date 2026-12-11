// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2026 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common.collect;

import static com.google.common.base.Preconditions.checkNotNull;

import com.google.errorprone.annotations.Immutable;
import com.google.errorprone.annotations.Var;
import java.io.Serializable;
import java.util.Collection;
import java.util.Iterator;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Implementation of {@link PersistentSet} that is backed by a {@link PersistentMap}. The elements
 * of the set are the keys of the map, and the values of the map are always {@link Boolean#TRUE}.
 *
 * <p>The query methods {@link #contains(Object)}, {@link #size()}, and {@link #isEmpty()} forward
 * to {@link java.util.Map#containsKey(Object)}, {@link java.util.Map#size()}, and {@link
 * java.util.Map#isEmpty()}, and {@link #iterator()} iterates over {@link java.util.Map#keySet()}.
 * All other query methods are inherited from {@link java.util.AbstractSet} and are based on these
 * four methods.
 *
 * <p>The copy operations apply the copy operations of the map and wrap the resulting map in a new
 * set, or return this set if the map returned itself:
 *
 * <ul>
 *   <li>{@link #addAndCopy(Object)} and {@link #addAllAndCopy(Iterable)} call {@link
 *       PersistentMap#putAndCopy(Object, Object)} once per element, without a preceding lookup.
 *       This relies on the map returning itself if it already contains the key with the identical
 *       value.
 *   <li>{@link #removeAndCopy(Object)} and {@link #removeAllAndCopy(Iterable)} call {@link
 *       java.util.Map#containsKey(Object)} once per element, and {@link
 *       PersistentMap#removeAndCopy(Object)} only for elements that are present. The check exists
 *       because a map is allowed to return a new instance when an absent key is removed (as {@link
 *       PathCopyingPersistentTreeMap#removeAndCopy(Object)} does), and without it removing an
 *       absent element would not return this set.
 *   <li>{@link #retainAllAndCopy(Collection)} calls {@link Collection#contains(Object)} of its
 *       argument once per element of this set, and {@link PersistentMap#removeAndCopy(Object)} for
 *       each element that is not retained.
 *   <li>{@link #empty()} returns this set if it is empty, and otherwise wraps the result of {@link
 *       PersistentMap#empty()}.
 * </ul>
 *
 * <p>Instances use default serialization, so the map is serialized as it is, and a set is
 * serializable if its map and its elements are. A consequence is that the values in the map of a
 * deserialized set are equal but not identical to {@link Boolean#TRUE}. The maps of the sets that
 * are derived from a deserialized set by copy operations can still contain these values for the
 * elements that were read from the stream. A map that compares values by identity (as {@link
 * PathCopyingPersistentTreeMap#putAndCopy(Comparable, Object)} does) thus does not return itself
 * when such an element is added again to such a set, and {@link #addAndCopy(Object)} and {@link
 * #addAllAndCopy(Iterable)} then return a new, equal set instead of this set. The map of that new
 * set contains the identical {@link Boolean#TRUE} for the added elements, so this does not happen
 * again for these elements in the new set and in the sets that are derived from it. This set is not
 * changed, so the same call on this set returns a new set again. All other copy operations are not
 * affected, because they do not compare values.
 */
@Immutable(containerOf = "E")
sealed class OurPersistentSetFromPersistentMap<E> extends AbstractImmutableSet<E>
    implements PersistentSet<E>, Serializable
    permits OurPersistentSortedSetFromPersistentSortedMap {

  private static final long serialVersionUID = -4735610629837240351L;

  @SuppressWarnings("serial") // This class only needs to be serializable if map is.
  private final PersistentMap<E, Boolean> map;

  OurPersistentSetFromPersistentMap(PersistentMap<E, Boolean> pMap) {
    map = checkNotNull(pMap);
  }

  final PersistentMap<E, Boolean> map() {
    return map;
  }

  /**
   * Create a set of the same kind as this set that is backed by the given map. All copy operations
   * use this method, so subclasses only need to override it and do not need to reimplement the copy
   * operations.
   *
   * @param pNewMap A map that was created from the map of this set by its copy operations.
   */
  OurPersistentSetFromPersistentMap<E> withMap(PersistentMap<E, Boolean> pNewMap) {
    return new OurPersistentSetFromPersistentMap<>(pNewMap);
  }

  @SuppressWarnings("ReferenceEquality") // cannot use equals() for check whether map is the same
  private PersistentSet<E> withMapIfChanged(PersistentMap<E, Boolean> pNewMap) {
    return pNewMap == map ? this : withMap(pNewMap);
  }

  @Override
  public PersistentSet<E> addAndCopy(E pElement) {
    // No check with containsKey() here in order to have only a single lookup. The map is expected
    // to return itself if the element is already present with the identical value. (The value is
    // not identical for elements that were read from the stream if this set was deserialized or
    // derived from a deserialized set, cf. the class documentation.)
    return withMapIfChanged(map.putAndCopy(pElement, Boolean.TRUE));
  }

  @Override
  public PersistentSet<E> removeAndCopy(Object pElement) {
    // The check is necessary for returning the same instance, because the map may return a new
    // instance for an absent key (for example, PathCopyingPersistentTreeMap.removeAndCopy).
    if (!map.containsKey(pElement)) {
      return this;
    }
    return withMapIfChanged(map.removeAndCopy(pElement));
  }

  @Override
  @SuppressWarnings("ReferenceEquality") // check whether the argument is this set itself
  public PersistentSet<E> addAllAndCopy(Iterable<? extends E> pElements) {
    checkNotNull(pElements);
    if (pElements == this) {
      return this;
    }

    @Var PersistentMap<E, Boolean> newMap = map;
    for (E element : pElements) {
      // no check with containsKey(), cf. addAndCopy()
      newMap = newMap.putAndCopy(element, Boolean.TRUE);
    }
    return withMapIfChanged(newMap);
  }

  @Override
  @SuppressWarnings("ReferenceEquality") // check whether the argument is this set itself
  public PersistentSet<E> removeAllAndCopy(Iterable<?> pElements) {
    checkNotNull(pElements);
    if (isEmpty()) {
      return this;
    }
    if (pElements == this) {
      return empty();
    }

    @Var PersistentMap<E, Boolean> newMap = map;
    for (Object element : pElements) {
      // check is necessary, cf. removeAndCopy()
      if (newMap.containsKey(element)) {
        newMap = newMap.removeAndCopy(element);
        if (newMap.isEmpty()) {
          break; // nothing left that the remaining elements could remove
        }
      }
    }
    return withMapIfChanged(newMap);
  }

  @Override
  @SuppressWarnings("ReferenceEquality") // check whether the argument is this set itself
  public PersistentSet<E> retainAllAndCopy(Collection<?> pElements) {
    checkNotNull(pElements);
    if (isEmpty() || pElements == this) {
      return this;
    }
    if (pElements.isEmpty()) {
      return empty();
    }

    // This always iterates over this set and removes the elements that are not retained, one map
    // operation per removed element. There is intentionally no fast path that would instead build
    // the result from the given collection if that is small compared to this set, because:
    // - Deciding this needs size() of this set, which takes linear time on the first call per
    //   instance for PathCopyingPersistentTreeMap.
    // - The result would need to contain the instances that are stored in this set, but
    //   PersistentMap has no method that returns the stored instance of a key. Keeping the equal
    //   object from the given collection instead would not be type-safe, because that is a
    //   Collection<?> and its elements need not be instances of E.
    // - Membership would then be decided by contains() of this set instead of contains() of the
    //   given collection. The two can disagree (for example with a different ordering or equality
    //   of a sorted collection), and they treat elements of a wrong type and null differently
    //   (ignore versus exception). The result of the same call would thus depend on the relative
    //   sizes of both sides, which is the known wart of AbstractSet.removeAll().
    // A safe variant that could be added in the future is a fast path only for the case that both
    // sides are sorted sets backed by PathCopyingPersistentTreeMap: there ordering, equality and
    // element type agree on both sides, and floorKey() returns the stored instance of an element.
    @Var PersistentMap<E, Boolean> newMap = map;
    for (E element : map.keySet()) {
      if (!pElements.contains(element)) {
        newMap = newMap.removeAndCopy(element);
      }
    }
    return withMapIfChanged(newMap);
  }

  @Override
  public PersistentSet<E> empty() {
    // The check makes this independent of whether the map always returns the same empty instance.
    return isEmpty() ? this : withMap(map.empty());
  }

  @Override
  public Iterator<E> iterator() {
    return map.keySet().iterator();
  }

  @Override
  public boolean contains(@Nullable Object pO) {
    return map.containsKey(pO);
  }

  @Override
  public int size() {
    return map.size();
  }

  @Override
  public boolean isEmpty() {
    return map.isEmpty();
  }
}

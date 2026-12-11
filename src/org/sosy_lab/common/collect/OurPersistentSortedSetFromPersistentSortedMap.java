// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2026 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common.collect;

import com.google.errorprone.annotations.DoNotCall;
import com.google.errorprone.annotations.Immutable;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.NavigableSet;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Implementation of {@link PersistentSortedSet} that is backed by a {@link PersistentSortedMap}.
 * The elements of the set are the keys of the map, and the values of the map are always {@link
 * Boolean#TRUE}.
 *
 * <p>The copy operations, {@link OurPersistentSetFromPersistentMap#contains(Object)}, {@link
 * OurPersistentSetFromPersistentMap#size()}, {@link OurPersistentSetFromPersistentMap#isEmpty()},
 * and {@link OurPersistentSetFromPersistentMap#iterator()} are inherited from {@link
 * OurPersistentSetFromPersistentMap} and described there, as is the default serialization. This
 * class adds the following:
 *
 * <ul>
 *   <li>{@link #comparator()}, {@link #first()}, {@link #last()}, {@link #lower(Object)}, {@link
 *       #floor(Object)}, {@link #ceiling(Object)}, and {@link #higher(Object)} forward to the
 *       corresponding methods of the map ({@link java.util.SortedMap#comparator()}, {@link
 *       java.util.SortedMap#firstKey()}, {@link java.util.NavigableMap#lowerKey(Object)}, etc.).
 *   <li>{@link #descendingIterator()}, {@link #descendingSet()}, and the methods for partial views
 *       ({@link #subSet(Object, Object)}, {@link #headSet(Object)}, {@link #tailSet(Object)} and
 *       their variants) forward to {@link PersistentSortedMap#keySet()}, so the views are views of
 *       the map and do not refer to this set.
 *   <li>{@link #equals(Object)} compares element-wise in linear time if the other object is a
 *       sorted set with the same ordering. ({@link
 *       java.util.AbstractCollection#containsAll(Collection)} is not overridden and performs one
 *       lookup per element of its argument.)
 *   <li>Every empty set that is backed by a {@link PathCopyingPersistentTreeMap} is the same
 *       instance, cf. {@link #create(PersistentSortedMap)}. This includes deserialized sets,
 *       because deserialization replaces such a set by that instance.
 * </ul>
 */
@Immutable(containerOf = "E")
final class OurPersistentSortedSetFromPersistentSortedMap<E>
    extends OurPersistentSetFromPersistentMap<E> implements PersistentSortedSet<E> {

  private static final long serialVersionUID = 6128347905178344082L;

  /**
   * The only empty instance that is backed by a {@link PathCopyingPersistentTreeMap}, like the
   * single empty instance of that map. It is defined in this class and not in {@link
   * PathCopyingPersistentTreeSet}, such that it is initialized before the first call to {@link
   * #create(PersistentSortedMap)}, independently of which of the two classes is loaded first.
   */
  private static final OurPersistentSortedSetFromPersistentSortedMap<?> EMPTY_TREE_SET =
      new OurPersistentSortedSetFromPersistentSortedMap<>(
          PathCopyingPersistentTreeMap.<String, Boolean>of());

  /** Use {@link #create(PersistentSortedMap)} instead. */
  private OurPersistentSortedSetFromPersistentSortedMap(PersistentSortedMap<E, Boolean> pMap) {
    super(pMap);
  }

  /**
   * Return a set that is backed by the given map. If the map is an empty {@link
   * PathCopyingPersistentTreeMap}, this is always the same instance.
   *
   * @param pMap A map whose values are all {@link Boolean#TRUE}.
   */
  static <E> OurPersistentSortedSetFromPersistentSortedMap<E> create(
      PersistentSortedMap<E, Boolean> pMap) {
    if (isEmptyTreeMap(pMap)) {
      // safe because the set is immutable and empty
      @SuppressWarnings("unchecked")
      OurPersistentSortedSetFromPersistentSortedMap<E> emptySet =
          (OurPersistentSortedSetFromPersistentSortedMap<E>) EMPTY_TREE_SET;
      return emptySet;
    }
    return new OurPersistentSortedSetFromPersistentSortedMap<>(pMap);
  }

  /** Whether a set for the given map needs to be the shared instance {@link #EMPTY_TREE_SET}. */
  private static boolean isEmptyTreeMap(PersistentMap<?, ?> pMap) {
    return pMap instanceof PathCopyingPersistentTreeMap<?, ?> && pMap.isEmpty();
  }

  private PersistentSortedMap<E, Boolean> sortedMap() {
    // Safe because the map of this class is always sorted, cf. constructor and withMap().
    return (PersistentSortedMap<E, Boolean>) map();
  }

  @Override
  OurPersistentSortedSetFromPersistentSortedMap<E> withMap(PersistentMap<E, Boolean> pNewMap) {
    // Safe because the given map was created from the map of this set by its copy operations,
    // and the copy operations of PersistentSortedMap return a PersistentSortedMap.
    return create((PersistentSortedMap<E, Boolean>) pNewMap);
  }

  // The following methods exist only for the more specific return type. The casts are safe because
  // the copy operations return either this instance or an instance created by withMap().

  @Override
  public PersistentSortedSet<E> addAndCopy(E pElement) {
    return (PersistentSortedSet<E>) super.addAndCopy(pElement);
  }

  @Override
  public PersistentSortedSet<E> removeAndCopy(Object pElement) {
    return (PersistentSortedSet<E>) super.removeAndCopy(pElement);
  }

  @Override
  public PersistentSortedSet<E> addAllAndCopy(Iterable<? extends E> pElements) {
    return (PersistentSortedSet<E>) super.addAllAndCopy(pElements);
  }

  @Override
  public PersistentSortedSet<E> removeAllAndCopy(Iterable<?> pElements) {
    return (PersistentSortedSet<E>) super.removeAllAndCopy(pElements);
  }

  @Override
  public PersistentSortedSet<E> retainAllAndCopy(Collection<?> pElements) {
    return (PersistentSortedSet<E>) super.retainAllAndCopy(pElements);
  }

  @Override
  public PersistentSortedSet<E> empty() {
    return (PersistentSortedSet<E>) super.empty();
  }

  @Override
  public Iterator<E> descendingIterator() {
    return sortedMap().keySet().descendingIterator();
  }

  @Override
  public boolean equals(@Nullable Object pO) {
    return Collections3.sortedSetEquals(this, pO);
  }

  @Override
  @SuppressWarnings("RedundantOverride") // to document that using super.hashCode is intended
  public int hashCode() {
    return super.hashCode();
  }

  @Override
  public @Nullable Comparator<? super E> comparator() {
    return sortedMap().comparator();
  }

  @Override
  public E first() {
    return sortedMap().firstKey();
  }

  @Override
  public E last() {
    return sortedMap().lastKey();
  }

  @Override
  public @Nullable E lower(@Nullable E pE) {
    return sortedMap().lowerKey(pE);
  }

  @Override
  public @Nullable E floor(@Nullable E pE) {
    return sortedMap().floorKey(pE);
  }

  @Override
  public @Nullable E ceiling(@Nullable E pE) {
    return sortedMap().ceilingKey(pE);
  }

  @Override
  public @Nullable E higher(@Nullable E pE) {
    return sortedMap().higherKey(pE);
  }

  @Deprecated
  @Override
  @DoNotCall
  public E pollFirst() {
    throw new UnsupportedOperationException();
  }

  @Deprecated
  @Override
  @DoNotCall
  public E pollLast() {
    throw new UnsupportedOperationException();
  }

  @Override
  public NavigableSet<E> descendingSet() {
    return sortedMap().keySet().descendingSet();
  }

  @Override
  public NavigableSet<E> subSet(@Nullable E pFromElement, @Nullable E pToElement) {
    return subSet(pFromElement, /* pFromInclusive= */ true, pToElement, /* pToInclusive= */ false);
  }

  @Override
  public NavigableSet<E> subSet(
      @Nullable E pFromElement,
      boolean pFromInclusive,
      @Nullable E pToElement,
      boolean pToInclusive) {
    return sortedMap().keySet().subSet(pFromElement, pFromInclusive, pToElement, pToInclusive);
  }

  @Override
  public NavigableSet<E> headSet(@Nullable E pToElement) {
    return headSet(pToElement, /* pInclusive= */ false);
  }

  @Override
  public NavigableSet<E> headSet(@Nullable E pToElement, boolean pInclusive) {
    return sortedMap().keySet().headSet(pToElement, pInclusive);
  }

  @Override
  public NavigableSet<E> tailSet(@Nullable E pFromElement) {
    return tailSet(pFromElement, /* pInclusive= */ true);
  }

  @Override
  public NavigableSet<E> tailSet(@Nullable E pFromElement, boolean pInclusive) {
    return sortedMap().keySet().tailSet(pFromElement, pInclusive);
  }

  /**
   * Serialization hook that keeps the guarantee of a single empty instance for sets backed by a
   * {@link PathCopyingPersistentTreeMap}, because default deserialization always creates a new
   * instance. All other sets are kept as they are. Replacing only empty sets is safe also for
   * object graphs with cycles, because an empty set has no element that could refer back to it.
   */
  private Object readResolve() {
    return isEmptyTreeMap(map()) ? EMPTY_TREE_SET : this;
  }
}

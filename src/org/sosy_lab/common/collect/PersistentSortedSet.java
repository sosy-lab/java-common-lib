// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2026 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common.collect;

import static com.google.common.base.Preconditions.checkArgument;

import com.google.errorprone.annotations.CheckReturnValue;
import com.google.errorprone.annotations.DoNotCall;
import com.google.errorprone.annotations.Immutable;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.NavigableSet;

/**
 * Sub-interface of {@link PersistentSet} analog to {@link NavigableSet}.
 *
 * <p>The views returned by {@link #subSet(Object, Object)}, {@link #headSet(Object)}, {@link
 * #tailSet(Object)}, their variants, and {@link #descendingSet()} are immutable, but they are not
 * necessarily persistent sets.
 *
 * <p>As for {@link PersistentSet}, the modifying operations inherited from {@link NavigableSet} are
 * not supported: they never modify the set and throw {@link UnsupportedOperationException}. The
 * exception that is thrown can differ for methods that this interface does not redeclare: on an
 * empty set, the default implementations of <code>removeFirst()</code> and <code>removeLast()
 * </code> (which exist since Java 21) throw {@link java.util.NoSuchElementException} instead.
 *
 * @param <E> The type of elements.
 * @see PathCopyingPersistentTreeSet
 */
@Immutable(containerOf = "E")
public interface PersistentSortedSet<E> extends PersistentSet<E>, NavigableSet<E> {

  /**
   * Create a persistent sorted set that is backed by the given persistent sorted map, similarly to
   * {@link Collections#newSetFromMap(Map)}. The characteristics of the returned set follow the
   * given map, for example regarding ordering, performance, and whether <code>null</code> is
   * supported as element. The set is serializable if the map and all elements are serializable.
   *
   * <p>Note that the result of {@link PathCopyingPersistentTreeMap#of()} cannot be passed directly
   * to this method without explicit type arguments. The compiler cannot infer the type arguments
   * for such a nested call, because the bound of the key type of {@link
   * PathCopyingPersistentTreeMap#of()} refers to the key type itself (<code>
   * K extends Comparable&lt;? super K&gt;</code>). The type arguments need to be given explicitly
   * for one of the two methods, for example <code>
   * PersistentSortedSet.newSetFromMap(PathCopyingPersistentTreeMap.&lt;E, Boolean&gt;of())</code>
   * or <code>PersistentSortedSet.&lt;E&gt;newSetFromMap(PathCopyingPersistentTreeMap.of())</code>.
   *
   * @param emptyMap An empty map that provides the implementation for the new set.
   * @return An empty set.
   * @throws IllegalArgumentException If the given map is not empty.
   */
  static <E> PersistentSortedSet<E> newSetFromMap(PersistentSortedMap<E, Boolean> emptyMap) {
    checkArgument(emptyMap.isEmpty(), "Map is non-empty");
    return OurPersistentSortedSetFromPersistentSortedMap.create(emptyMap);
  }

  @Override
  @CheckReturnValue
  PersistentSortedSet<E> addAndCopy(E element);

  @Override
  @CheckReturnValue
  PersistentSortedSet<E> removeAndCopy(Object element);

  @Override
  @CheckReturnValue
  PersistentSortedSet<E> addAllAndCopy(Iterable<? extends E> elements);

  @Override
  @CheckReturnValue
  PersistentSortedSet<E> removeAllAndCopy(Iterable<?> elements);

  @Override
  @CheckReturnValue
  PersistentSortedSet<E> retainAllAndCopy(Collection<?> elements);

  @Override
  @CheckReturnValue
  PersistentSortedSet<E> empty();

  @Override
  NavigableSet<E> descendingSet();

  @Override
  NavigableSet<E> subSet(E pFromElement, E pToElement);

  @Override
  NavigableSet<E> subSet(
      E pFromElement, boolean pFromInclusive, E pToElement, boolean pToInclusive);

  @Override
  NavigableSet<E> headSet(E pToElement);

  @Override
  NavigableSet<E> headSet(E pToElement, boolean pInclusive);

  @Override
  NavigableSet<E> tailSet(E pFromElement);

  @Override
  NavigableSet<E> tailSet(E pFromElement, boolean pInclusive);

  /**
   * @throws UnsupportedOperationException Always.
   * @deprecated Unsupported operation.
   */
  @Deprecated
  @Override
  @DoNotCall
  E pollFirst();

  /**
   * @throws UnsupportedOperationException Always.
   * @deprecated Unsupported operation.
   */
  @Deprecated
  @Override
  @DoNotCall
  E pollLast();
}

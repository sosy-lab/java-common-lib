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
import com.google.errorprone.annotations.CompatibleWith;
import com.google.errorprone.annotations.DoNotCall;
import com.google.errorprone.annotations.Immutable;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Interface for persistent sets. A persistent data structure is immutable, but provides cheap
 * copy-and-write operations. Thus all write operations ({@link #addAndCopy(Object)}, {@link
 * #removeAndCopy(Object)}, etc.) will not modify the current instance, but return an updated
 * instance instead. If an operation does not change the content of the set, it may return the
 * current instance.
 *
 * <p>All modifying operations inherited from {@link Set} are not supported: they never modify the
 * set and throw {@link UnsupportedOperationException}. All collections and iterators returned by
 * methods of this interface are also immutable.
 *
 * <p>Instances of this interface are thread-safe as long as published safely.
 *
 * @param <E> The type of elements.
 * @see PathCopyingPersistentTreeSet
 */
@Immutable(containerOf = "E")
public interface PersistentSet<E> extends Set<E> {

  /**
   * Create a persistent set that is backed by the given persistent map, similarly to {@link
   * Collections#newSetFromMap(Map)}. The characteristics of the returned set follow the given map,
   * for example regarding performance, iteration order, and whether <code>null</code> is supported
   * as element. The set is serializable if the map and all elements are serializable.
   *
   * <p>The returned set is never a {@link PersistentSortedSet}, even if the map is sorted. Use
   * {@link PersistentSortedSet#newSetFromMap(PersistentSortedMap)} for this.
   *
   * <p>Note that the result of {@link PathCopyingPersistentTreeMap#of()} cannot be passed directly
   * to this method without explicit type arguments. The compiler cannot infer the type arguments
   * for such a nested call, because the bound of the key type of {@link
   * PathCopyingPersistentTreeMap#of()} refers to the key type itself (<code>
   * K extends Comparable&lt;? super K&gt;</code>). The type arguments need to be given explicitly
   * for one of the two methods, for example <code>
   * PersistentSet.newSetFromMap(PathCopyingPersistentTreeMap.&lt;E, Boolean&gt;of())</code> or
   * <code>PersistentSet.&lt;E&gt;newSetFromMap(PathCopyingPersistentTreeMap.of())</code>.
   *
   * @param emptyMap An empty map that provides the implementation for the new set.
   * @return An empty set.
   * @throws IllegalArgumentException If the given map is not empty.
   */
  static <E> PersistentSet<E> newSetFromMap(PersistentMap<E, Boolean> emptyMap) {
    checkArgument(emptyMap.isEmpty(), "Map is non-empty");
    return new OurPersistentSetFromPersistentMap<>(emptyMap);
  }

  /**
   * Replacement for {@link #add(Object)} that returns an updated set.
   *
   * @throws ClassCastException If the class of the given element prevents it from being added to
   *     this set.
   * @throws NullPointerException If the given element is <code>null</code> and this set does not
   *     permit <code>null</code> elements.
   */
  @CheckReturnValue
  PersistentSet<E> addAndCopy(E element);

  /**
   * Replacement for {@link #remove(Object)} that returns an updated set.
   *
   * @throws ClassCastException If the class of the given element is incompatible with this set
   *     (optional).
   * @throws NullPointerException If the given element is <code>null</code> and this set does not
   *     permit <code>null</code> elements (optional).
   */
  @CheckReturnValue
  PersistentSet<E> removeAndCopy(@CompatibleWith("E") Object element);

  /**
   * Replacement for {@link #addAll(Collection)} that returns an updated set.
   *
   * <p>Note that an object that is itself an {@link Iterable} of its own type, such as {@link
   * java.nio.file.Path}, is accepted as argument if it has the element type of this set. It is then
   * not added as one element, but its parts are added instead.
   *
   * @throws ClassCastException If the class of a given element prevents it from being added to this
   *     set.
   * @throws NullPointerException If the argument is <code>null</code>, or if a given element is
   *     <code>null</code> and this set does not permit <code>null</code> elements.
   */
  @CheckReturnValue
  PersistentSet<E> addAllAndCopy(Iterable<? extends E> elements);

  /**
   * Replacement for {@link #removeAll(Collection)} that returns an updated set.
   *
   * @throws ClassCastException If the class of a given element is incompatible with this set
   *     (optional).
   * @throws NullPointerException If the argument is <code>null</code> (always), or if a given
   *     element is <code>null</code> and this set does not permit <code>null</code> elements
   *     (optional).
   */
  @CheckReturnValue
  PersistentSet<E> removeAllAndCopy(Iterable<?> elements);

  /**
   * Replacement for {@link #retainAll(Collection)} that returns an updated set.
   *
   * @throws ClassCastException If the class of an element of this set is incompatible with the
   *     given collection, or the class of a given element is incompatible with this set (optional).
   * @throws NullPointerException If the argument is <code>null</code> (always), or if one of this
   *     set and the given collection contains <code>null</code> and the other one does not permit
   *     <code>null</code> elements (optional).
   */
  @CheckReturnValue
  PersistentSet<E> retainAllAndCopy(Collection<?> elements);

  /**
   * Replacement for {@link #clear()} that returns an empty instance.
   *
   * <p>An implementation may return one shared instance for all empty sets, but this is only
   * guaranteed where an implementation documents it, as for example {@link
   * PathCopyingPersistentTreeSet} does.
   */
  @CheckReturnValue
  PersistentSet<E> empty();

  /**
   * @throws UnsupportedOperationException Always.
   * @deprecated Unsupported operation.
   */
  @Override
  @Deprecated
  @DoNotCall
  boolean add(E pE);

  /**
   * @throws UnsupportedOperationException Always.
   * @deprecated Unsupported operation.
   */
  @Override
  @Deprecated
  @DoNotCall
  boolean remove(Object pO);

  /**
   * @throws UnsupportedOperationException Always.
   * @deprecated Unsupported operation.
   */
  @Override
  @Deprecated
  @DoNotCall
  boolean addAll(Collection<? extends E> pC);

  /**
   * @throws UnsupportedOperationException Always.
   * @deprecated Unsupported operation.
   */
  @Override
  @Deprecated
  @DoNotCall
  boolean removeAll(Collection<?> pC);

  /**
   * @throws UnsupportedOperationException Always.
   * @deprecated Unsupported operation.
   */
  @Override
  @Deprecated
  @DoNotCall
  boolean retainAll(Collection<?> pC);

  /**
   * @throws UnsupportedOperationException Always.
   * @deprecated Unsupported operation.
   */
  @Override
  @Deprecated
  @DoNotCall
  boolean removeIf(Predicate<? super E> pFilter);

  /**
   * @throws UnsupportedOperationException Always.
   * @deprecated Unsupported operation.
   */
  @Override
  @Deprecated
  @DoNotCall
  void clear();
}

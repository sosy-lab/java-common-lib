// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2026 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common.collect;

import static com.google.common.base.Preconditions.checkNotNull;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import java.util.Collection;
import java.util.stream.Collector;

/**
 * Factory methods for {@link PersistentSortedSet}s that are backed by a {@link
 * PathCopyingPersistentTreeMap}. The elements are always compared according to their natural
 * ordering, which needs to be consistent with equals.
 *
 * <p>The sets that this class creates have the following properties in addition to what {@link
 * PersistentSortedSet} specifies:
 *
 * <ul>
 *   <li><b>Performance:</b> {@link PersistentSortedSet#addAndCopy(Object)}, {@link
 *       java.util.Set#contains(Object)}, and {@link PersistentSortedSet#removeAndCopy(Object)} are
 *       guaranteed to run in O(log n) time, like {@link
 *       PathCopyingPersistentTreeMap#putAndCopy(Comparable, Object)}, {@link
 *       PathCopyingPersistentTreeMap#containsKey(Object)}, and {@link
 *       PathCopyingPersistentTreeMap#removeAndCopy(Object)}. {@link
 *       PersistentSortedSet#addAllAndCopy(Iterable)} performs at most one insertion per given
 *       element. {@link PersistentSortedSet#removeAllAndCopy(Iterable)} performs at most one lookup
 *       per given element and additionally at most one removal per given element that is present.
 *       {@link java.util.Set#containsAll(Collection)} performs at most one lookup per given
 *       element, also if its argument is a sorted set. {@link
 *       PersistentSortedSet#retainAllAndCopy(Collection)} calls {@link Collection#contains(Object)}
 *       of its argument at most once per element of the set and performs at most one removal per
 *       element that is not retained, so its argument should have a fast implementation of that
 *       method (for example, a {@link java.util.Set}).
 *   <li><b>Size:</b> As for {@link PathCopyingPersistentTreeMap#size()}, the size of a set is not
 *       stored but computed by counting all elements when {@link java.util.Set#size()} is called.
 *       Each instance remembers the result, so only the first call per instance takes linear time,
 *       but every copy operation that changes the content returns a new instance. This also affects
 *       the methods that call {@link java.util.Set#size()} internally: {@link
 *       java.util.Set#equals(Object)} if the other object is a different {@link java.util.Set},
 *       {@link java.util.Set#toArray()} and its variants, and the traversal of {@link
 *       java.util.SortedSet#spliterator()} and thus of {@link Collection#stream()} and {@link
 *       Collection#parallelStream()}. {@link java.util.Set#isEmpty()} always takes constant time
 *       and should be preferred for checking whether a set is empty.
 *   <li><b>Unsupported elements:</b> <code>null</code> is not a permitted element. The methods of
 *       this class throw {@link NullPointerException} for <code>null</code> as argument or as one
 *       of the given elements, and so do {@link PersistentSortedSet#addAndCopy(Object)} for <code>
 *       null</code> as argument and {@link PersistentSortedSet#addAllAndCopy(Iterable)} for a
 *       <code>null</code> element in its argument. Queries and removals may throw {@link
 *       NullPointerException} for <code>null</code>, and {@link ClassCastException} for an object
 *       that cannot be compared with the elements of the set, no matter whether it is passed as
 *       argument or as an element of the argument. This concerns {@link
 *       java.util.Set#contains(Object)}, {@link java.util.Set#containsAll(Collection)}, {@link
 *       PersistentSortedSet#removeAndCopy(Object)}, {@link
 *       PersistentSortedSet#removeAllAndCopy(Iterable)}, the navigation methods ({@link
 *       java.util.NavigableSet#lower(Object)}, {@link java.util.NavigableSet#floor(Object)}, {@link
 *       java.util.NavigableSet#ceiling(Object)}, {@link java.util.NavigableSet#higher(Object)}),
 *       and the methods for partial views ({@link PersistentSortedSet#subSet(Object, Object)},
 *       {@link PersistentSortedSet#headSet(Object)}, {@link PersistentSortedSet#tailSet(Object)}
 *       and their variants). {@link PersistentSortedSet#retainAllAndCopy(Collection)} passes on
 *       every exception that {@link Collection#contains(Object)} of its argument throws for an
 *       element of the set.
 *   <li><b>Same instance if nothing changes:</b> Every copy operation that does not change the
 *       content of a set returns the same instance and not only an equal set. This holds for all
 *       six copy operations, for example for adding an element that is already contained and for
 *       removing or retaining a collection without any effect. There is one exception, which
 *       concerns every set that was deserialized and every set that was derived from such a set by
 *       copy operations: If {@link PersistentSortedSet#addAndCopy(Object)} or {@link
 *       PersistentSortedSet#addAllAndCopy(Iterable)} is called on such a set with an element that
 *       the set contains and that was read from the stream, the result may be a new set that is
 *       equal to the old one. The returned set and all sets that are derived from it do not show
 *       this effect for that element again, but the set on which the operation was called is
 *       unchanged and keeps showing it. Adding other elements and all other copy operations are not
 *       affected. A set for which the guarantee holds without exception can be created from a
 *       deserialized set with <code>
 *       PathCopyingPersistentTreeSet.&lt;E&gt;of().addAllAndCopy(deserializedSet)</code>. {@link
 *       #copyOf(Iterable)} does not do this, because it returns the same instance for such a set.
 *       (The reason for the exception is that {@link
 *       PathCopyingPersistentTreeMap#putAndCopy(Comparable, Object)} compares values by identity,
 *       and the values that deserialization creates for the map of a set are not identical to
 *       {@link Boolean#TRUE}.)
 *   <li><b>Single empty set:</b> Every empty set is the same instance as the one returned by {@link
 *       #of()}, no matter how it was created: by a factory method or collector of this class, by
 *       {@link PersistentSortedSet#empty()}, by removing all elements with any other copy
 *       operation, or by deserialization.
 *   <li><b>Serialization:</b> The sets are serializable if all their elements are serializable.
 *       They use default serialization, which writes the map of the set as it is.
 * </ul>
 *
 * <p>All this also holds for sets that are created with {@link
 * PersistentSortedSet#newSetFromMap(PersistentSortedMap)} from {@link
 * PathCopyingPersistentTreeMap#of()}, because these are the same sets.
 */
public final class PathCopyingPersistentTreeSet {

  // TODO: PathCopyingPersistentTreeMap#size() does not read a stored value but counts the nodes of
  // the tree lazily, so the first call on every instance takes linear time. Every copy operation
  // that changes the content creates a new instance, so for example a loop that adds an element
  // and then asks for the size takes quadratic time. The sets created by this class inherit this,
  // also for the methods that call size() implicitly (cf. the class documentation). This should be
  // solved in the map, not here, cf. https://github.com/sosy-lab/java-common-lib/issues/64
  // ("Eager size tracking of PathCopyingPersistentTreeMap");
  // https://github.com/sosy-lab/java-common-lib/pull/51 is one approach for this.

  private PathCopyingPersistentTreeSet() {}

  /** Return the empty set. This method always returns the same instance. */
  public static <E extends Comparable<? super E>> PersistentSortedSet<E> of() {
    // This returns the single empty instance that is kept by the implementation class.
    return PersistentSortedSet.newSetFromMap(PathCopyingPersistentTreeMap.<E, Boolean>of());
  }

  /** Return a set that contains exactly the given element. */
  public static <E extends Comparable<? super E>> PersistentSortedSet<E> of(E element) {
    return PathCopyingPersistentTreeSet.<E>of().addAndCopy(checkNotNull(element));
  }

  /**
   * Return a set that contains the given elements. Duplicate elements are ignored. If the given
   * elements are already a set as created by this class, this method does not copy but returns the
   * same instance.
   *
   * <p>Note that an object that is itself an {@link Iterable} of its own type, such as {@link
   * java.nio.file.Path}, is accepted as argument and then not added as one element, but its parts
   * are added instead.
   */
  public static <E extends Comparable<? super E>> PersistentSortedSet<E> copyOf(
      Iterable<? extends E> elements) {
    checkNotNull(elements);

    if (elements instanceof OurPersistentSortedSetFromPersistentSortedMap<?> set
        && set.map() instanceof PathCopyingPersistentTreeMap<?, ?>) {
      // safe because the set is immutable and thus covariant
      @SuppressWarnings("unchecked")
      PersistentSortedSet<E> result = (PersistentSortedSet<E>) set;
      return result;
    }

    return PathCopyingPersistentTreeSet.<E>of().addAllAndCopy(elements);
  }

  /**
   * Return a {@link Collector} that accumulates elements into a set as created by this class.
   * Duplicate elements are ignored.
   */
  public static <E extends Comparable<? super E>>
      Collector<E, ?, PersistentSortedSet<E>> toPathCopyingPersistentTreeSet() {
    return Collector.<E, Accumulator<E>, PersistentSortedSet<E>>of(
        Accumulator::new, Accumulator::add, Accumulator::addAll, accumulator -> accumulator.set);
  }

  /** Mutable holder of a set for {@link #toPathCopyingPersistentTreeSet()}. */
  private static final class Accumulator<E extends Comparable<? super E>> {

    private PersistentSortedSet<E> set = of();

    private void add(E pElement) {
      set = set.addAndCopy(pElement);
    }

    /** Add the elements of the other holder, which a parallel stream collected separately. */
    @CanIgnoreReturnValue
    private Accumulator<E> addAll(Accumulator<E> pOther) {
      set = set.addAllAndCopy(pOther.set);
      return this;
    }
  }
}

// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2026 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common.collect;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;
import static org.sosy_lab.common.collect.PathCopyingPersistentTreeSet.toPathCopyingPersistentTreeSet;

import com.google.common.collect.ContiguousSet;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.ImmutableSortedSet;
import com.google.common.collect.Iterables;
import com.google.common.testing.EqualsTester;
import com.google.common.testing.SerializableTester;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.chrono.ChronoLocalDate;
import java.util.Collections;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.Test;

public class PathCopyingPersistentTreeSetTest {

  @Test
  public void testOf() {
    PersistentSortedSet<String> set = PathCopyingPersistentTreeSet.of();
    assertThat(set).isEmpty();
    assertThat(set.comparator()).isNull();

    assertThat(set.addAndCopy("b").addAndCopy("a")).containsExactly("a", "b").inOrder();
    assertThat(set).isEmpty();

    assertThat(PathCopyingPersistentTreeSet.<String>of()).isSameInstanceAs(set);
  }

  @Test
  public void testOfElement() {
    PersistentSortedSet<String> set = PathCopyingPersistentTreeSet.of("a");
    assertThat(set).containsExactly("a");
    assertThat(set).isEqualTo(ImmutableSet.of("a"));
    assertThat(set.removeAndCopy("a")).isEmpty();
  }

  @Test
  public void testCopyOf() {
    assertThat(PathCopyingPersistentTreeSet.<String>copyOf(ImmutableList.of())).isEmpty();

    ImmutableList<String> elements = ImmutableList.of("c", "a", "d", "a", "b", "c");
    PersistentSortedSet<String> set = PathCopyingPersistentTreeSet.copyOf(elements);
    assertThat(set).containsExactly("a", "b", "c", "d").inOrder();
    assertThat(set).isEqualTo(new TreeSet<>(elements));

    // Iterable that is not a Collection
    Iterable<String> iterable = Iterables.concat(elements.subList(0, 3), elements.subList(3, 6));
    assertThat(PathCopyingPersistentTreeSet.copyOf(iterable))
        .containsExactly("a", "b", "c", "d")
        .inOrder();
  }

  @Test
  public void testCopyOfExistingSet() {
    PersistentSortedSet<String> set =
        PathCopyingPersistentTreeSet.copyOf(ImmutableList.of("c", "a", "b"));
    assertThat(PathCopyingPersistentTreeSet.copyOf(set)).isSameInstanceAs(set);

    PersistentSortedSet<String> empty = PathCopyingPersistentTreeSet.of();
    assertThat(PathCopyingPersistentTreeSet.copyOf(empty)).isSameInstanceAs(empty);

    PersistentSortedSet<String> fromMap =
        PersistentSortedSet.newSetFromMap(PathCopyingPersistentTreeMap.<String, Boolean>of())
            .addAndCopy("a");
    assertThat(PathCopyingPersistentTreeSet.copyOf(fromMap)).isSameInstanceAs(fromMap);

    // Views are not persistent sets and need to be copied.
    NavigableSet<String> view = set.headSet("c", /* pInclusive= */ false);
    PersistentSortedSet<String> copyOfView = PathCopyingPersistentTreeSet.copyOf(view);
    assertThat(copyOfView).containsExactly("a", "b").inOrder();
    assertThat(copyOfView.addAndCopy("x")).containsExactly("a", "b", "x").inOrder();
    assertThat(view).containsExactly("a", "b").inOrder();
  }

  @Test
  public void testCopyOfExistingSetOfSubtype() {
    // LocalDate implements ChronoLocalDate, which implements Comparable<ChronoLocalDate>
    PersistentSortedSet<LocalDate> dates =
        PathCopyingPersistentTreeSet.copyOf(
            ImmutableList.of(LocalDate.of(2026, 12, 10), LocalDate.of(2020, 1, 1)));

    PersistentSortedSet<ChronoLocalDate> copy = PathCopyingPersistentTreeSet.copyOf(dates);
    assertThat(copy).isSameInstanceAs(dates);
    assertThat(copy.addAndCopy(LocalDate.of(2023, 6, 15)))
        .containsExactly(
            LocalDate.of(2020, 1, 1), LocalDate.of(2023, 6, 15), LocalDate.of(2026, 12, 10))
        .inOrder();
    assertThat(dates).hasSize(2);
  }

  @Test
  public void testCollector() {
    assertThat(Stream.<String>empty().collect(toPathCopyingPersistentTreeSet())).isEmpty();

    PersistentSortedSet<String> set =
        Stream.of("c", "a", "d", "a", "b", "c").collect(toPathCopyingPersistentTreeSet());
    assertThat(set).containsExactly("a", "b", "c", "d").inOrder();
  }

  @Test
  public void testCollectorParallel() {
    ImmutableSortedSet<Integer> numbers = ContiguousSet.closedOpen(0, 1000);
    assertThat(
            Stream.concat(numbers.stream(), numbers.descendingSet().stream())
                .parallel()
                .collect(toPathCopyingPersistentTreeSet()))
        .containsExactlyElementsIn(numbers)
        .inOrder();
    assertThat(numbers.parallelStream().collect(toPathCopyingPersistentTreeSet()))
        .containsExactlyElementsIn(numbers)
        .inOrder();
  }

  // Tests for the guarantees that the documentation of PathCopyingPersistentTreeSet gives
  // in addition to those of PersistentSortedSet.

  @Test
  public void testSameInstanceIfNothingChanges() {
    PersistentSortedSet<String> empty = PathCopyingPersistentTreeSet.of();
    PersistentSortedSet<String> abc =
        PathCopyingPersistentTreeSet.copyOf(ImmutableList.of("a", "b", "c"));
    String equalButNotIdentical = String.valueOf(new char[] {'b'});
    assertThat(equalButNotIdentical).isNotSameInstanceAs("b");

    assertThat(abc.addAndCopy("b")).isSameInstanceAs(abc);
    assertThat(abc.addAndCopy(equalButNotIdentical)).isSameInstanceAs(abc);
    assertThat(abc.addAllAndCopy(ImmutableList.of("c", "a", "c"))).isSameInstanceAs(abc);
    assertThat(abc.addAllAndCopy(abc)).isSameInstanceAs(abc);
    checkSameInstanceIfNoPresentElementIsAdded(empty, abc);
  }

  @Test
  public void testSameInstanceIfNothingChangesAfterSerialization() {
    PersistentSortedSet<String> empty =
        SerializableTester.reserializeAndAssert(PathCopyingPersistentTreeSet.<String>of());
    PersistentSortedSet<String> abc =
        SerializableTester.reserializeAndAssert(
            PathCopyingPersistentTreeSet.copyOf(ImmutableList.of("a", "b", "c")));
    assertThat(abc).containsExactly("a", "b", "c").inOrder();
    checkSameInstanceIfNoPresentElementIsAdded(empty, abc);

    // deserialized sets need to be usable
    PersistentSortedSet<String> abcd = abc.addAndCopy("d");
    assertThat(abcd.addAndCopy("d")).isSameInstanceAs(abcd);
    assertThat(abcd.removeAndCopy("a")).containsExactly("b", "c", "d").inOrder();
    assertThat(empty.addAndCopy("a")).containsExactly("a");
    assertThat(abc).containsExactly("a", "b", "c").inOrder();
  }

  // The following tests are for the documented exception to "same instance if nothing changes":
  // Adding an element that is contained and was read from the stream may return a new set. For
  // such calls the tests only check that the result is equal, and they check for the same instance
  // only where the documentation guarantees it.

  @Test
  public void testAddPresentElementToDeserializedSet() {
    PersistentSortedSet<String> abc =
        SerializableTester.reserialize(
            PathCopyingPersistentTreeSet.copyOf(ImmutableList.of("a", "b", "c")));
    ImmutableList<String> cab = ImmutableList.of("c", "a", "b");

    // repeated calls on the deserialized set
    PersistentSortedSet<String> abcWithB = abc.addAndCopy("b");
    new EqualsTester()
        .addEqualityGroup(
            abc, abcWithB, abc.addAndCopy("b"), abc.addAllAndCopy(cab), abc.addAllAndCopy(cab))
        .testEquals();
    assertThat(abcWithB).containsExactly("a", "b", "c").inOrder();

    // The returned set and the sets derived from it do not show the effect for the same element.
    assertThat(abcWithB.addAndCopy("b")).isSameInstanceAs(abcWithB);
    assertThat(abcWithB.addAllAndCopy(ImmutableList.of("b", "b"))).isSameInstanceAs(abcWithB);
    PersistentSortedSet<String> abcdWithB = abcWithB.addAndCopy("d");
    assertThat(abcdWithB.addAndCopy("b")).isSameInstanceAs(abcdWithB);
    PersistentSortedSet<String> bcWithB = abcWithB.removeAndCopy("a");
    assertThat(bcWithB.addAndCopy("b")).isSameInstanceAs(bcWithB);

    PersistentSortedSet<String> abcWithAll = abc.addAllAndCopy(cab);
    assertThat(abcWithAll.addAllAndCopy(cab)).isSameInstanceAs(abcWithAll);
    assertThat(abcWithAll.addAndCopy("a")).isSameInstanceAs(abcWithAll);
    PersistentSortedSet<String> abWithAll = abcWithAll.removeAndCopy("c");
    assertThat(abWithAll.addAllAndCopy(ImmutableList.of("b", "a"))).isSameInstanceAs(abWithAll);

    assertThat(abc).containsExactly("a", "b", "c").inOrder();
  }

  @Test
  public void testAddPresentElementToSetDerivedFromDeserializedSet() {
    PersistentSortedSet<String> abc =
        SerializableTester.reserialize(
            PathCopyingPersistentTreeSet.copyOf(ImmutableList.of("a", "b", "c")));

    // derived by an add
    PersistentSortedSet<String> abcd = abc.addAndCopy("d");
    assertThat(abcd.addAndCopy("a")).isEqualTo(abcd);
    assertThat(abcd.addAllAndCopy(ImmutableList.of("c", "b"))).isEqualTo(abcd);
    assertThat(abcd.addAndCopy("a")).containsExactly("a", "b", "c", "d").inOrder();
    // "d" was not read from the stream
    assertThat(abcd.addAndCopy("d")).isSameInstanceAs(abcd);

    // derived by a removal
    PersistentSortedSet<String> bc = abc.removeAndCopy("a");
    assertThat(bc.addAndCopy("b")).isEqualTo(bc);
    assertThat(bc.addAllAndCopy(ImmutableList.of("c", "b"))).isEqualTo(bc);
    assertThat(bc.addAndCopy("b")).containsExactly("b", "c").inOrder();

    // All other copy operations are not affected, also on derived sets.
    assertThat(abcd.removeAndCopy("x")).isSameInstanceAs(abcd);
    assertThat(abcd.addAllAndCopy(ImmutableList.of())).isSameInstanceAs(abcd);
    assertThat(abcd.retainAllAndCopy(ImmutableList.of("d", "c", "b", "a"))).isSameInstanceAs(abcd);
    assertThat(bc.removeAllAndCopy(ImmutableList.of("a", "x"))).isSameInstanceAs(bc);
    assertThat(bc.retainAllAndCopy(abc)).isSameInstanceAs(bc);

    assertThat(abcd).containsExactly("a", "b", "c", "d").inOrder();
    assertThat(bc).containsExactly("b", "c").inOrder();
  }

  @Test
  public void testFullGuaranteeForSetBuiltFromDeserializedSet() {
    PersistentSortedSet<String> empty = PathCopyingPersistentTreeSet.of();
    PersistentSortedSet<String> deserialized =
        SerializableTester.reserialize(
            PathCopyingPersistentTreeSet.copyOf(ImmutableList.of("a", "b", "c")));

    // copyOf() returns the same instance and thus does not create such a set.
    assertThat(PathCopyingPersistentTreeSet.copyOf(deserialized)).isSameInstanceAs(deserialized);

    PersistentSortedSet<String> abc =
        PathCopyingPersistentTreeSet.<String>of().addAllAndCopy(deserialized);
    assertThat(abc).isEqualTo(deserialized);
    assertThat(abc).containsExactly("a", "b", "c").inOrder();

    assertThat(abc.addAndCopy("b")).isSameInstanceAs(abc);
    assertThat(abc.addAllAndCopy(ImmutableList.of("c", "a", "c"))).isSameInstanceAs(abc);
    assertThat(abc.addAllAndCopy(deserialized)).isSameInstanceAs(abc);
    assertThat(abc.addAllAndCopy(abc)).isSameInstanceAs(abc);
    checkSameInstanceIfNoPresentElementIsAdded(empty, abc);

    // also for sets derived from it
    PersistentSortedSet<String> abcd = abc.addAndCopy("d");
    assertThat(abcd.addAllAndCopy(deserialized)).isSameInstanceAs(abcd);
    PersistentSortedSet<String> bc = abc.removeAndCopy("a");
    assertThat(bc.addAllAndCopy(ImmutableList.of("b", "c"))).isSameInstanceAs(bc);
  }

  /**
   * Check all operations without effect, except for those that add an element that is already
   * present (including the set itself as argument), because these are affected by serialization.
   */
  private static void checkSameInstanceIfNoPresentElementIsAdded(
      PersistentSortedSet<String> empty, PersistentSortedSet<String> abc) {
    assertThat(abc.removeAndCopy("x")).isSameInstanceAs(abc);
    assertThat(abc.addAllAndCopy(ImmutableList.of())).isSameInstanceAs(abc);
    assertThat(abc.removeAllAndCopy(ImmutableList.of())).isSameInstanceAs(abc);
    assertThat(abc.removeAllAndCopy(ImmutableList.of("x", "y"))).isSameInstanceAs(abc);
    assertThat(abc.retainAllAndCopy(ImmutableList.of("d", "c", "b", "a"))).isSameInstanceAs(abc);
    assertThat(abc.retainAllAndCopy(abc)).isSameInstanceAs(abc);

    assertThat(empty.removeAndCopy("x")).isSameInstanceAs(empty);
    assertThat(empty.addAllAndCopy(ImmutableList.of())).isSameInstanceAs(empty);
    assertThat(empty.addAllAndCopy(empty)).isSameInstanceAs(empty);
    assertThat(empty.removeAllAndCopy(abc)).isSameInstanceAs(empty);
    assertThat(empty.removeAllAndCopy(empty)).isSameInstanceAs(empty);
    assertThat(empty.retainAllAndCopy(ImmutableList.of())).isSameInstanceAs(empty);
    assertThat(empty.retainAllAndCopy(abc)).isSameInstanceAs(empty);
    assertThat(empty.empty()).isSameInstanceAs(empty);
  }

  @Test
  public void testSingleEmptyInstance() {
    PersistentSortedSet<String> empty = PathCopyingPersistentTreeSet.of();
    PersistentSortedSet<String> abc =
        PathCopyingPersistentTreeSet.copyOf(ImmutableList.of("a", "b", "c"));

    // factory methods
    assertThat(PathCopyingPersistentTreeSet.<String>of()).isSameInstanceAs(empty);
    assertThat(PathCopyingPersistentTreeSet.<Integer>of()).isSameInstanceAs(empty);
    assertThat(PathCopyingPersistentTreeSet.<String>copyOf(ImmutableList.of()))
        .isSameInstanceAs(empty);
    assertThat(Stream.<String>empty().collect(toPathCopyingPersistentTreeSet()))
        .isSameInstanceAs(empty);
    assertThat(
            PersistentSortedSet.newSetFromMap(PathCopyingPersistentTreeMap.<String, Boolean>of()))
        .isSameInstanceAs(empty);

    // copy operations
    assertThat(PathCopyingPersistentTreeSet.of("a").removeAndCopy("a")).isSameInstanceAs(empty);
    assertThat(abc.empty()).isSameInstanceAs(empty);
    assertThat(abc.removeAllAndCopy(abc)).isSameInstanceAs(empty);
    assertThat(abc.removeAllAndCopy(ImmutableList.of("c", "x", "b", "a"))).isSameInstanceAs(empty);
    assertThat(abc.retainAllAndCopy(ImmutableList.of())).isSameInstanceAs(empty);
    assertThat(abc.retainAllAndCopy(ImmutableList.of("x", "y"))).isSameInstanceAs(empty);
    assertThat(abc.removeAndCopy("b").removeAndCopy("a").removeAndCopy("c"))
        .isSameInstanceAs(empty);

    // serialization
    assertThat(SerializableTester.reserialize(empty)).isSameInstanceAs(empty);
    assertThat(SerializableTester.reserialize(abc).empty()).isSameInstanceAs(empty);
    assertThat(SerializableTester.reserialize(abc).removeAllAndCopy(abc)).isSameInstanceAs(empty);

    // the empty set needs to stay usable and unchanged
    assertThat(empty.addAndCopy("x")).containsExactly("x");
    assertThat(empty).isEmpty();
  }

  /**
   * Owner of a set whose elements refer back to the owner, such that there is a cyclic object
   * graph.
   */
  private static final class Owner implements Serializable {

    private static final long serialVersionUID = 4273836193204218767L;

    @SuppressWarnings("serial") // The sets used in the test are serializable.
    private PersistentSortedSet<Item> items = PathCopyingPersistentTreeSet.of();
  }

  /** Element that refers to the owner of the set that contains it. */
  private static final class Item implements Comparable<Item>, Serializable {

    private static final long serialVersionUID = -2318062390758165438L;

    private final String name;
    private final Owner owner;

    Item(String pName, Owner pOwner) {
      name = pName;
      owner = pOwner;
    }

    @Override
    public int compareTo(Item pOther) {
      return name.compareTo(pOther.name);
    }

    @Override
    public boolean equals(@Nullable Object pOther) {
      return pOther instanceof Item other && name.equals(other.name);
    }

    @Override
    public int hashCode() {
      return name.hashCode();
    }

    @Override
    public String toString() {
      return name;
    }
  }

  @Test
  public void testSerializationOfCyclicObjectGraph() {
    Owner owner = new Owner();
    owner.items =
        PathCopyingPersistentTreeSet.copyOf(
            ImmutableList.of(new Item("b", owner), new Item("a", owner)));

    // Serialization starts at the owner, so the set is read while the owner is being read.
    Owner newOwner = SerializableTester.reserialize(owner);
    assertThat(newOwner).isNotSameInstanceAs(owner);
    assertThat(newOwner.items).isEqualTo(owner.items);
    assertThat(newOwner.items).hasSize(2);
    for (Item item : newOwner.items) {
      assertThat(item.owner).isSameInstanceAs(newOwner);
    }

    // Serialization starts at the set, so the elements and with them the reference back to the
    // set are read while the set is being read.
    PersistentSortedSet<Item> newItems = SerializableTester.reserialize(owner.items);
    assertThat(newItems).isEqualTo(owner.items);
    assertThat(newItems).hasSize(2);
    for (Item item : newItems) {
      assertThat(item.owner).isNotSameInstanceAs(owner);
      assertThat(item.owner).isSameInstanceAs(newItems.first().owner);
      assertThat(item.owner.items).isSameInstanceAs(newItems);
      assertThat(item.owner.items).isEqualTo(owner.items);
    }

    // deserialized set needs to be usable
    assertThat(newItems.addAndCopy(new Item("c", owner)).removeAndCopy(new Item("a", owner)))
        .containsExactly(new Item("b", owner), new Item("c", owner))
        .inOrder();
  }

  @Test
  public void testNullIsRejected() {
    PersistentSortedSet<String> empty = PathCopyingPersistentTreeSet.of();
    PersistentSortedSet<String> abc =
        PathCopyingPersistentTreeSet.copyOf(ImmutableList.of("a", "b", "c"));
    List<String> nullStrings = Collections.singletonList(null);

    // factory methods and collector
    assertThrows(NullPointerException.class, () -> PathCopyingPersistentTreeSet.of(null));
    assertThrows(NullPointerException.class, () -> PathCopyingPersistentTreeSet.copyOf(null));
    assertThrows(
        NullPointerException.class, () -> PathCopyingPersistentTreeSet.copyOf(nullStrings));
    assertThrows(
        NullPointerException.class,
        () -> nullStrings.stream().collect(toPathCopyingPersistentTreeSet()));

    // Adding null always throws. Queries and removals with null are only documented as "may
    // throw", so there is intentionally no assertion for them.
    for (PersistentSortedSet<String> set : ImmutableList.of(empty, abc)) {
      assertThrows(NullPointerException.class, () -> set.addAndCopy(null));
      assertThrows(NullPointerException.class, () -> set.addAllAndCopy(nullStrings));
    }

    assertThat(abc).containsExactly("a", "b", "c").inOrder();
  }

  @Test
  public void testRetainAllAndCopyPassesOnExceptions() {
    PersistentSortedSet<String> abc =
        PathCopyingPersistentTreeSet.copyOf(ImmutableList.of("a", "b", "c"));
    // Declared with a wildcard because elements of the wrong type are intended here.
    ImmutableList<?> numbers = ImmutableList.of(1, 2);

    // TreeSet.contains() throws for a String if the set contains numbers, and this exception of
    // the given collection is passed on. Queries and removals with elements of a wrong type on
    // the set itself are only documented as "may throw", so there is no assertion for them.
    assertThrows(ClassCastException.class, () -> abc.retainAllAndCopy(new TreeSet<>(numbers)));

    assertThat(abc).containsExactly("a", "b", "c").inOrder();
  }
}

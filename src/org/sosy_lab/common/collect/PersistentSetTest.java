// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2026 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common.collect;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;
import static org.junit.Assert.assertThrows;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.ImmutableSortedSet;
import com.google.common.collect.Iterables;
import com.google.common.testing.EqualsTester;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.NavigableSet;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests for the static factory method of {@link PersistentSet}. Furthermore, this class contains
 * with {@link GeneralPersistentSetTests} the tests for all implementations of {@link
 * PersistentSet}.
 */
public class PersistentSetTest {

  @Test
  public void testNewSetFromMap() {
    PersistentMap<String, Boolean> map = PathCopyingPersistentTreeMap.of();
    PersistentSet<String> set = PersistentSet.newSetFromMap(map);
    assertThat(set).isEmpty();

    assertThat(set.addAndCopy("b").addAndCopy("a")).containsExactly("a", "b");
    assertThat(set).isEmpty();
    assertThat(map).isEmpty();
  }

  @Test
  public void testNewSetFromMapIsNeverSorted() {
    PersistentSortedMap<String, Boolean> sortedMap = PathCopyingPersistentTreeMap.of();
    PersistentSet<String> set = PersistentSet.newSetFromMap(sortedMap);

    assertThat(set).isNotInstanceOf(PersistentSortedSet.class);
    assertThat(set.addAndCopy("a")).isNotInstanceOf(PersistentSortedSet.class);
    assertThat(set.addAndCopy("a").removeAndCopy("a")).isNotInstanceOf(PersistentSortedSet.class);
    assertThat(set.addAndCopy("a").empty()).isNotInstanceOf(PersistentSortedSet.class);
  }

  @Test
  public void testNewSetFromMapNonEmptyMap() {
    PersistentMap<String, Boolean> map =
        PathCopyingPersistentTreeMap.<String, Boolean>of().putAndCopy("a", true);
    assertThrows(IllegalArgumentException.class, () -> PersistentSet.newSetFromMap(map));
  }

  @Test
  public void testNewSetFromMapNull() {
    assertThrows(NullPointerException.class, () -> PersistentSet.newSetFromMap(null));
  }

  /**
   * Tests for all implementations of {@link PersistentSet}. They rely only on what the interface
   * guarantees. In particular they never expect that an operation returns the same instance, that
   * the elements have a specific order, or that some elements are rejected.
   *
   * <p>This is a nested class of a test class (and not a top-level class) because then the build
   * keeps it out of the published artifacts, and its name does not end with <code>Test</code>
   * because it cannot be executed on its own. A test class for an implementation extends this class
   * and implements {@link #createEmptySet()}.
   */
  public abstract static class GeneralPersistentSetTests {

    /** Create an empty instance of the implementation under test. */
    abstract PersistentSet<String> createEmptySet();

    final PersistentSet<String> createSet(String... pElements) {
      return createEmptySet().addAllAndCopy(Arrays.asList(pElements));
    }

    private @Nullable PersistentSet<String> set;

    @Before
    public void setUp() {
      set = createEmptySet();
    }

    @After
    public void tearDown() {
      set = null;
    }

    private void add(String element) {
      PersistentSet<String> oldSet = set;
      int oldSetSize = oldSet.size();
      ImmutableSet<String> oldSetContent = ImmutableSet.copyOf(oldSet);
      boolean wasPresent = oldSet.contains(element);

      set = set.addAndCopy(element);

      assertThat(oldSet).hasSize(oldSetSize);
      assertThat(oldSet).containsExactlyElementsIn(oldSetContent);
      assertThat(oldSet.contains(element)).isEqualTo(wasPresent);

      assertThat(set).contains(element);

      if (wasPresent) {
        assertThat(set).hasSize(oldSetSize);
        assertThat(set).containsExactlyElementsIn(oldSetContent);
        new EqualsTester().addEqualityGroup(set, oldSet).testEquals();

      } else {
        assertThat(set).hasSize(oldSetSize + 1);
        assertThat(set).containsAtLeastElementsIn(oldSetContent);
        assertThat(set).isNotEqualTo(oldSet);
      }
    }

    private void remove(String element) {
      PersistentSet<String> oldSet = set;
      int oldSetSize = oldSet.size();
      ImmutableSet<String> oldSetContent = ImmutableSet.copyOf(oldSet);
      boolean wasPresent = oldSet.contains(element);

      set = set.removeAndCopy(element);

      assertThat(oldSet).hasSize(oldSetSize);
      assertThat(oldSet).containsExactlyElementsIn(oldSetContent);
      assertThat(oldSet.contains(element)).isEqualTo(wasPresent);

      assertThat(set).doesNotContain(element);

      if (wasPresent) {
        assertThat(set).hasSize(oldSetSize - 1);
        assertThat(oldSetContent).containsAtLeastElementsIn(set);
        assertThat(set).isNotEqualTo(oldSet);

      } else {
        assertThat(set).hasSize(oldSetSize);
        assertThat(set).containsExactlyElementsIn(oldSetContent);
        new EqualsTester().addEqualityGroup(set, oldSet).testEquals();
      }
    }

    @Test
    public void testEmpty() {
      assertThat(set).isEmpty();
      assertThat(set).hasSize(0);
      assertThat(set.hashCode()).isEqualTo(0);
      assertThat(set.iterator().hasNext()).isFalse();
      assertThat(set.contains("a")).isFalse();
    }

    @Test
    public void testSingleElement() {
      add("a");
      assertThat(set).containsExactly("a");
      assertThat(set.hashCode()).isEqualTo("a".hashCode());

      remove("a");
      testEmpty();
    }

    @Test
    public void testAddRemove() {
      add("b");
      add("a");
      add("c");
      assertThat(set).containsExactly("a", "b", "c");

      remove("x");
      remove("b");
      assertThat(set).containsExactly("a", "c");

      add("b");
      assertThat(set).containsExactly("a", "b", "c");

      remove("c");
      remove("a");
      remove("b");
      testEmpty();
    }

    @Test
    public void testDuplicates() {
      add("a");
      add("b");
      add("a");
      add("b");
      assertThat(set).containsExactly("a", "b");

      String equalButNotIdentical = String.valueOf(new char[] {'b'});
      assertThat(equalButNotIdentical).isNotSameInstanceAs("b");
      add(equalButNotIdentical);
      assertThat(set).containsExactly("a", "b");
    }

    @Test
    public void testOperationsWithoutChange() {
      PersistentSet<String> abc = createSet("a", "b", "c");

      new EqualsTester()
          .addEqualityGroup(
              abc,
              abc.addAndCopy("b"),
              abc.removeAndCopy("x"),
              abc.addAllAndCopy(ImmutableList.of()),
              abc.addAllAndCopy(ImmutableList.of("c", "a", "c")),
              abc.addAllAndCopy(abc),
              abc.removeAllAndCopy(ImmutableList.of()),
              abc.removeAllAndCopy(ImmutableList.of("x", "y")),
              abc.retainAllAndCopy(ImmutableList.of("d", "c", "b", "a")),
              abc.retainAllAndCopy(abc))
          .addEqualityGroup(
              set,
              set.removeAndCopy("x"),
              set.empty(),
              set.addAllAndCopy(ImmutableList.of()),
              set.addAllAndCopy(set),
              set.removeAllAndCopy(ImmutableList.of()),
              set.removeAllAndCopy(abc),
              set.removeAllAndCopy(set),
              set.retainAllAndCopy(ImmutableList.of()),
              set.retainAllAndCopy(abc),
              set.retainAllAndCopy(set))
          .testEquals();

      assertThat(abc).containsExactly("a", "b", "c");
      assertThat(abc.addAndCopy("b")).hasSize(3);
      assertThat(set).isEmpty();
    }

    @Test
    public void testEmptyCopy() {
      PersistentSet<String> abc = createSet("a", "b", "c");

      PersistentSet<String> empty = abc.empty();
      assertThat(empty).isEmpty();
      assertThat(empty).hasSize(0);
      assertThat(abc).containsExactly("a", "b", "c");
      new EqualsTester()
          .addEqualityGroup(empty, empty.empty(), set)
          .addEqualityGroup(abc)
          .testEquals();

      // empty instance needs to be usable
      assertThat(empty.addAndCopy("x")).containsExactly("x");
      assertThat(empty).isEmpty();
    }

    @Test
    public void testAddAllAndCopy() {
      PersistentSet<String> abc = createSet("a", "b", "c");

      PersistentSet<String> result = abc.addAllAndCopy(ImmutableList.of("e", "a", "d", "e"));
      assertThat(result).containsExactly("a", "b", "c", "d", "e");
      assertThat(result).hasSize(5);
      assertThat(result).isNotEqualTo(abc);
      assertThat(abc).containsExactly("a", "b", "c");

      assertThat(abc.addAllAndCopy(ImmutableList.of())).containsExactly("a", "b", "c");
      assertThat(abc.addAllAndCopy(abc)).containsExactly("a", "b", "c");
      assertThat(abc.addAllAndCopy(ImmutableList.of("c", "a", "c"))).containsExactly("a", "b", "c");

      assertThat(set.addAllAndCopy(abc)).containsExactly("a", "b", "c");
      assertThat(set.addAllAndCopy(ImmutableList.of("a", "a"))).containsExactly("a");
      assertThat(set.addAllAndCopy(ImmutableList.of())).isEmpty();
      assertThat(set.addAllAndCopy(set)).isEmpty();
      assertThat(set).isEmpty();
    }

    @Test
    public void testRemoveAllAndCopy() {
      PersistentSet<String> abc = createSet("a", "b", "c");

      PersistentSet<String> result = abc.removeAllAndCopy(ImmutableList.of("c", "x", "a", "c"));
      assertThat(result).containsExactly("b");
      assertThat(result).hasSize(1);
      assertThat(result).isNotEqualTo(abc);
      assertThat(abc).containsExactly("a", "b", "c");

      assertThat(abc.removeAllAndCopy(ImmutableList.of())).containsExactly("a", "b", "c");
      assertThat(abc.removeAllAndCopy(ImmutableList.of("x", "y"))).containsExactly("a", "b", "c");

      // arguments that remove everything
      assertThat(abc.removeAllAndCopy(abc)).isEmpty();
      assertThat(abc.removeAllAndCopy(ImmutableList.of("c", "b", "a", "x", "a"))).isEmpty();
      assertThat(abc.removeAllAndCopy(abc).addAndCopy("x")).containsExactly("x");
      assertThat(abc).containsExactly("a", "b", "c");

      assertThat(set.removeAllAndCopy(ImmutableList.of())).isEmpty();
      assertThat(set.removeAllAndCopy(abc)).isEmpty();
      assertThat(set.removeAllAndCopy(set)).isEmpty();
    }

    @Test
    public void testRetainAllAndCopy() {
      PersistentSet<String> abc = createSet("a", "b", "c");

      PersistentSet<String> result = abc.retainAllAndCopy(ImmutableList.of("x", "b", "b"));
      assertThat(result).containsExactly("b");
      assertThat(result).hasSize(1);
      assertThat(result).isNotEqualTo(abc);
      assertThat(abc).containsExactly("a", "b", "c");

      assertThat(abc.retainAllAndCopy(abc)).containsExactly("a", "b", "c");
      assertThat(abc.retainAllAndCopy(ImmutableList.of("d", "c", "b", "a")))
          .containsExactly("a", "b", "c");

      // arguments that retain nothing
      assertThat(abc.retainAllAndCopy(ImmutableList.of())).isEmpty();
      assertThat(abc.retainAllAndCopy(ImmutableSet.of("x", "y"))).isEmpty();
      assertThat(abc.retainAllAndCopy(ImmutableList.of()).addAndCopy("x")).containsExactly("x");
      assertThat(abc).containsExactly("a", "b", "c");

      assertThat(set.retainAllAndCopy(ImmutableList.of())).isEmpty();
      assertThat(set.retainAllAndCopy(abc)).isEmpty();
      assertThat(set.retainAllAndCopy(set)).isEmpty();
    }

    @Test
    public void testBulkOperationsWithIterable() {
      PersistentSet<String> abc = createSet("a", "b", "c");
      // Iterables that are not a Collection
      Iterable<String> ad = Iterables.concat(ImmutableList.of("a"), ImmutableList.of("d"));
      Iterable<String> none = Iterables.concat();
      assertThat(ad).isNotInstanceOf(Collection.class);
      assertThat(none).isNotInstanceOf(Collection.class);

      assertThat(abc.addAllAndCopy(ad)).containsExactly("a", "b", "c", "d");
      assertThat(abc.removeAllAndCopy(ad)).containsExactly("b", "c");
      assertThat(set.addAllAndCopy(ad)).containsExactly("a", "d");
      assertThat(set.removeAllAndCopy(ad)).isEmpty();
      assertThat(abc.addAllAndCopy(none)).containsExactly("a", "b", "c");
      assertThat(abc.removeAllAndCopy(none)).containsExactly("a", "b", "c");
      assertThat(abc).containsExactly("a", "b", "c");
    }

    @Test
    public void testBulkOperationsWithNullArgument() {
      // also for an empty set, where no element of the argument would be needed
      for (PersistentSet<String> testSet : ImmutableList.of(set, createSet("a", "b", "c"))) {
        assertThrows(NullPointerException.class, () -> testSet.addAllAndCopy(null));
        assertThrows(NullPointerException.class, () -> testSet.removeAllAndCopy(null));
        assertThrows(NullPointerException.class, () -> testSet.retainAllAndCopy(null));
      }
    }

    @Test
    public void testEqualsOtherImplementations() {
      PersistentMap<String, Boolean> unsortedMap = PathCopyingPersistentTreeMap.of();
      ImmutableList<String> abc = ImmutableList.of("a", "b", "c");

      // Different implementations need to be equal in both directions.
      new EqualsTester()
          .addEqualityGroup(
              createSet("a", "b", "c"),
              PersistentSet.newSetFromMap(unsortedMap).addAllAndCopy(abc),
              PathCopyingPersistentTreeSet.copyOf(abc))
          .addEqualityGroup(
              createEmptySet(),
              PersistentSet.newSetFromMap(unsortedMap),
              PathCopyingPersistentTreeSet.<String>of())
          .addEqualityGroup(
              createSet("a", "b"),
              PersistentSet.newSetFromMap(unsortedMap).addAndCopy("b").addAndCopy("a"),
              PathCopyingPersistentTreeSet.of("b").addAndCopy("a"))
          .testEquals();
    }

    @Test
    public void testEquals() {
      ImmutableList<String> abc = ImmutableList.of("a", "b", "c");
      NavigableSet<String> reverseAbc = new TreeSet<>(Comparator.reverseOrder());
      reverseAbc.addAll(abc);

      new EqualsTester()
          .addEqualityGroup(
              createSet("a", "b", "c"),
              createSet("c", "b", "a", "c"),
              createSet("a", "b", "c", "d").removeAndCopy("d"),
              new HashSet<>(abc),
              new TreeSet<>(abc),
              reverseAbc,
              ImmutableSet.copyOf(abc),
              ImmutableSortedSet.copyOf(abc))
          .addEqualityGroup(
              createEmptySet(),
              createSet("a").removeAndCopy("a"),
              createSet("a").empty(),
              new HashSet<>(),
              new TreeSet<>(),
              ImmutableSet.of(),
              ImmutableSortedSet.of())
          .addEqualityGroup(createSet("a", "b"), ImmutableSet.of("a", "b"))
          .addEqualityGroup(createSet("a", "b", "d"), ImmutableSortedSet.of("a", "b", "d"))
          .addEqualityGroup(ImmutableSet.of(1, 2, 3), ImmutableSortedSet.of(1, 2, 3))
          .addEqualityGroup(abc)
          // equals() must not throw for sets with elements that this set may not support
          .addEqualityGroup(new HashSet<>(Arrays.asList("a", "b", null)))
          .testEquals();
    }

    @Test
    public void testRandom() {
      int iterations = 200;
      Random rnd = new Random(3987432434L); // static seed for reproducibility
      Set<String> comparison = new HashSet<>();

      // random add/remove operations, small range of elements to get collisions
      for (int i = 0; i < iterations; i++) {
        String element = Integer.toString(rnd.nextInt(50));

        if (rnd.nextInt(3) > 0) {
          add(element);
          comparison.add(element);
        } else {
          remove(element);
          comparison.remove(element);
        }
        checkEqualTo(comparison);
      }

      // random bulk operations
      for (int i = 0; i < iterations; i++) {
        Set<String> elements = new HashSet<>();
        int count = rnd.nextInt(10);
        for (int j = 0; j < count; j++) {
          elements.add(Integer.toString(rnd.nextInt(50)));
        }
        PersistentSet<String> oldSet = set;
        ImmutableSet<String> oldComparison = ImmutableSet.copyOf(comparison);

        switch (rnd.nextInt(5)) {
          case 0 -> {
            // rarely, because it shrinks the set considerably
            set = set.retainAllAndCopy(elements);
            comparison.retainAll(elements);
          }
          case 1, 2 -> {
            set = set.removeAllAndCopy(elements);
            comparison.removeAll(elements);
          }
          default -> {
            set = set.addAllAndCopy(elements);
            comparison.addAll(elements);
          }
        }

        assertThat(oldSet).isEqualTo(oldComparison);
        checkEqualTo(comparison);
      }

      // clear set
      for (String element : ImmutableList.copyOf(comparison)) {
        remove(element);
        comparison.remove(element);
        checkEqualTo(comparison);
      }

      testEmpty();
    }

    private void checkEqualTo(Set<String> comparison) {
      assertThat(set).isEqualTo(comparison);
      assertThat(comparison).isEqualTo(set);
      assertThat(set.hashCode()).isEqualTo(comparison.hashCode());
      assertWithMessage("isEmpty()").that(set.isEmpty()).isEqualTo(comparison.isEmpty());
      assertThat(set).hasSize(comparison.size());
      assertThat(set).containsExactlyElementsIn(comparison);
      assertThat(set.containsAll(comparison)).isTrue();
    }
  }
}

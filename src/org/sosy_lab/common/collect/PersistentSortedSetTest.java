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
import com.google.common.collect.Ordering;
import com.google.errorprone.annotations.Var;
import java.util.Arrays;
import java.util.NavigableSet;
import java.util.NoSuchElementException;
import java.util.Random;
import java.util.TreeSet;
import org.junit.Test;

/**
 * Tests for the static factory method of {@link PersistentSortedSet}. Furthermore, this class
 * contains with {@link GeneralPersistentSortedSetTests} the tests for all implementations of {@link
 * PersistentSortedSet}.
 */
public class PersistentSortedSetTest {

  @Test
  public void testNewSetFromMap() {
    PersistentSortedMap<String, Boolean> map = PathCopyingPersistentTreeMap.of();
    PersistentSortedSet<String> set = PersistentSortedSet.newSetFromMap(map);
    assertThat(set).isEmpty();

    assertThat(set.addAndCopy("b").addAndCopy("a")).containsExactly("a", "b").inOrder();
    assertThat(set).isEmpty();
    assertThat(map).isEmpty();
  }

  @Test
  public void testNewSetFromMapNonEmptyMap() {
    PersistentSortedMap<String, Boolean> map =
        PathCopyingPersistentTreeMap.<String, Boolean>of().putAndCopy("a", true);
    assertThrows(IllegalArgumentException.class, () -> PersistentSortedSet.newSetFromMap(map));
  }

  @Test
  public void testNewSetFromMapNull() {
    assertThrows(NullPointerException.class, () -> PersistentSortedSet.newSetFromMap(null));
  }

  /**
   * Tests for all implementations of {@link PersistentSortedSet} whose elements are sorted
   * according to their natural ordering. They rely only on what the interface guarantees, and they
   * include all tests for {@link PersistentSet}.
   *
   * <p>This is a nested class for the reasons given at {@link
   * PersistentSetTest.GeneralPersistentSetTests}. A test class for an implementation extends this
   * class and implements {@link #createEmptySet()}.
   */
  public abstract static class GeneralPersistentSortedSetTests
      extends PersistentSetTest.GeneralPersistentSetTests {

    @Override
    abstract PersistentSortedSet<String> createEmptySet();

    private PersistentSortedSet<String> createSortedSet(String... pElements) {
      return createEmptySet().addAllAndCopy(Arrays.asList(pElements));
    }

    @Test
    public void testEmptySortedSet() {
      PersistentSortedSet<String> set = createEmptySet();
      assertThat(set.comparator()).isNull();
      assertThrows(NoSuchElementException.class, set::first);
      assertThrows(NoSuchElementException.class, set::last);
      assertThat(set.lower("a")).isNull();
      assertThat(set.floor("a")).isNull();
      assertThat(set.ceiling("a")).isNull();
      assertThat(set.higher("a")).isNull();
      assertThat(set.descendingSet()).isEmpty();
      assertThat(set.descendingIterator().hasNext()).isFalse();
      assertThat(set.headSet("a", /* pInclusive= */ true)).isEmpty();
      assertThat(set.tailSet("a", /* pInclusive= */ true)).isEmpty();
    }

    @Test
    public void testSingleElementSortedSet() {
      PersistentSortedSet<String> set = createSortedSet("b");
      assertThat(set.first()).isEqualTo("b");
      assertThat(set.last()).isEqualTo("b");
      assertThat(set.lower("b")).isNull();
      assertThat(set.floor("b")).isEqualTo("b");
      assertThat(set.ceiling("b")).isEqualTo("b");
      assertThat(set.higher("b")).isNull();
      assertThat(set.higher("a")).isEqualTo("b");
      assertThat(set.lower("c")).isEqualTo("b");
      assertThat(set.headSet("b")).isEmpty();
      assertThat(set.tailSet("b")).containsExactly("b");
    }

    @Test
    public void testOrdering() {
      @Var PersistentSortedSet<String> set = createEmptySet();

      set = set.addAndCopy("c");
      assertThat(set).containsExactly("c").inOrder();

      set = set.addAndCopy("a");
      assertThat(set).containsExactly("a", "c").inOrder();

      set = set.addAndCopy("d");
      assertThat(set).containsExactly("a", "c", "d").inOrder();

      set = set.addAndCopy("b");
      assertThat(set).containsExactly("a", "b", "c", "d").inOrder();

      set = set.addAndCopy("c");
      assertThat(set).containsExactly("a", "b", "c", "d").inOrder();
      assertThat(set.first()).isEqualTo("a");
      assertThat(set.last()).isEqualTo("d");
      assertThat(set.descendingSet()).containsExactly("d", "c", "b", "a").inOrder();

      set = set.removeAndCopy("a");
      assertThat(set).containsExactly("b", "c", "d").inOrder();
      assertThat(set.first()).isEqualTo("b");

      assertThat(createSortedSet("d", "b", "d", "a", "c", "b"))
          .containsExactly("a", "b", "c", "d")
          .inOrder();
    }

    @Test
    public void testBulkOperationsKeepOrdering() {
      PersistentSortedSet<String> set = createSortedSet("e", "c", "a");

      assertThat(set.addAllAndCopy(ImmutableList.of("f", "b", "d")))
          .containsExactly("a", "b", "c", "d", "e", "f")
          .inOrder();
      assertThat(set.removeAllAndCopy(ImmutableList.of("c", "x")))
          .containsExactly("a", "e")
          .inOrder();
      assertThat(set.retainAllAndCopy(ImmutableList.of("e", "x", "a")))
          .containsExactly("a", "e")
          .inOrder();
      assertThat(set.empty()).isEmpty();
      assertThat(set).containsExactly("a", "c", "e").inOrder();
    }

    @Test
    public void testViewsAreImmutable() {
      PersistentSortedSet<String> set = createSortedSet("a", "b", "c", "d");
      NavigableSet<String> view = set.subSet("b", "d");
      assertThat(view).containsExactly("b", "c").inOrder();

      assertThrows(UnsupportedOperationException.class, () -> view.add("bb"));
      assertThrows(UnsupportedOperationException.class, () -> view.remove("b"));
      assertThrows(UnsupportedOperationException.class, view::clear);
      assertThrows(UnsupportedOperationException.class, view::pollFirst);
      assertThrows(UnsupportedOperationException.class, () -> set.descendingSet().remove("a"));
      assertThat(set).containsExactly("a", "b", "c", "d").inOrder();
    }

    @Test
    @SuppressWarnings({"DoNotCall", "deprecation"}) // test that the unsupported methods throw
    public void testPollThrows() {
      PersistentSortedSet<String> set = createSortedSet("a", "b", "c");

      assertThrows(UnsupportedOperationException.class, set::pollFirst);
      assertThrows(UnsupportedOperationException.class, set::pollLast);
      assertThrows(UnsupportedOperationException.class, () -> createEmptySet().pollFirst());
      assertThrows(UnsupportedOperationException.class, () -> createEmptySet().pollLast());
      assertThat(set).containsExactly("a", "b", "c").inOrder();
    }

    @Test
    public void testRandomNavigation() {
      int iterations = 200;
      Random rnd = new Random(3987432434L); // static seed for reproducibility
      NavigableSet<String> comparison = new TreeSet<>();
      @Var PersistentSortedSet<String> set = createEmptySet();

      for (int i = 0; i < iterations; i++) {
        String element = Integer.toString(rnd.nextInt(100));

        if (rnd.nextInt(3) > 0) {
          set = set.addAndCopy(element);
          comparison.add(element);
        } else {
          set = set.removeAndCopy(element);
          comparison.remove(element);
        }

        checkEqualTo(comparison, set);
        checkEqualTo(comparison.descendingSet(), set.descendingSet());
        assertThat(ImmutableList.copyOf(set.descendingIterator()))
            .containsExactlyElementsIn(comparison.descendingSet())
            .inOrder();
        checkNavigation(comparison, set, Integer.toString(rnd.nextInt(100)));
        checkPartialSets(comparison, set, rnd);
      }
    }

    private static void checkNavigation(
        NavigableSet<String> comparison, NavigableSet<String> set, String element) {
      assertWithMessage("lower()").that(set.lower(element)).isEqualTo(comparison.lower(element));
      assertWithMessage("floor()").that(set.floor(element)).isEqualTo(comparison.floor(element));
      assertWithMessage("ceiling()")
          .that(set.ceiling(element))
          .isEqualTo(comparison.ceiling(element));
      assertWithMessage("higher()").that(set.higher(element)).isEqualTo(comparison.higher(element));
    }

    private static void checkPartialSets(
        NavigableSet<String> comparison, PersistentSortedSet<String> set, Random rnd) {
      String element1 = Integer.toString(rnd.nextInt(100));
      String element2 = Integer.toString(rnd.nextInt(100));

      checkEqualTo(comparison.tailSet(element1, /* inclusive= */ true), set.tailSet(element1));
      checkEqualTo(
          comparison.tailSet(element1, /* inclusive= */ true),
          set.tailSet(element1, /* pInclusive= */ true));
      checkEqualTo(
          comparison.tailSet(element1, /* inclusive= */ false),
          set.tailSet(element1, /* pInclusive= */ false));
      checkEqualTo(comparison.headSet(element2, /* inclusive= */ false), set.headSet(element2));
      checkEqualTo(
          comparison.headSet(element2, /* inclusive= */ true),
          set.headSet(element2, /* pInclusive= */ true));
      checkEqualTo(
          comparison.headSet(element2, /* inclusive= */ false),
          set.headSet(element2, /* pInclusive= */ false));

      String low = Ordering.natural().min(element1, element2);
      String high = Ordering.natural().max(element1, element2);
      checkEqualTo(
          comparison.subSet(low, /* fromInclusive= */ true, high, /* toInclusive= */ false),
          set.subSet(low, high));
      checkEqualTo(
          comparison.subSet(low, /* fromInclusive= */ true, high, /* toInclusive= */ true),
          set.subSet(low, /* pFromInclusive= */ true, high, /* pToInclusive= */ true));
      checkEqualTo(
          comparison.subSet(low, /* fromInclusive= */ true, high, /* toInclusive= */ false),
          set.subSet(low, /* pFromInclusive= */ true, high, /* pToInclusive= */ false));
      checkEqualTo(
          comparison.subSet(low, /* fromInclusive= */ false, high, /* toInclusive= */ true),
          set.subSet(low, /* pFromInclusive= */ false, high, /* pToInclusive= */ true));
      checkEqualTo(
          comparison.subSet(low, /* fromInclusive= */ false, high, /* toInclusive= */ false),
          set.subSet(low, /* pFromInclusive= */ false, high, /* pToInclusive= */ false));
    }

    private static void checkEqualTo(NavigableSet<String> comparison, NavigableSet<String> set) {
      assertThat(set).isEqualTo(comparison);
      assertThat(comparison).isEqualTo(set);
      assertThat(set.hashCode()).isEqualTo(comparison.hashCode());
      assertWithMessage("isEmpty()").that(set.isEmpty()).isEqualTo(comparison.isEmpty());
      assertThat(set).hasSize(comparison.size());
      assertThat(set).containsExactlyElementsIn(comparison).inOrder();
      if (!comparison.isEmpty()) {
        assertWithMessage("first()").that(set.first()).isEqualTo(comparison.first());
        assertWithMessage("last()").that(set.last()).isEqualTo(comparison.last());
      }
    }
  }
}

// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2026 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common.collect;

import static com.google.common.truth.Truth.assertThat;

import com.google.common.collect.Ordering;
import com.google.common.collect.testing.SetTestSuiteBuilder;
import com.google.common.collect.testing.TestStringSetGenerator;
import com.google.common.collect.testing.features.CollectionFeature;
import com.google.common.collect.testing.features.CollectionSize;
import com.google.common.testing.SerializableTester;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import junit.framework.JUnit4TestAdapter;
import junit.framework.TestSuite;
import org.junit.Test;

/**
 * Runs the general tests for {@link OurPersistentSetFromPersistentMap}, with a {@link
 * PathCopyingPersistentTreeMap} as backing map.
 */
public class OurPersistentSetFromPersistentMapTest
    extends PersistentSetTest.GeneralPersistentSetTests {

  private static class PersistentSetGenerator extends TestStringSetGenerator {

    @Override
    protected Set<String> create(String[] pElements) {
      return createEmptyUnsortedSet().addAllAndCopy(Arrays.asList(pElements));
    }

    @Override
    public List<String> order(List<String> pInsertionOrder) {
      // The backing map is sorted, even if the set does not know it.
      return Ordering.natural().sortedCopy(pInsertionOrder);
    }
  }

  public static junit.framework.Test suite() {
    TestSuite suite = new TestSuite();
    suite.addTest(new JUnit4TestAdapter(OurPersistentSetFromPersistentMapTest.class));

    suite.addTest(
        SetTestSuiteBuilder.using(new PersistentSetGenerator())
            .named("OurPersistentSetFromPersistentMap")
            .withFeatures(
                CollectionFeature.KNOWN_ORDER, CollectionFeature.SERIALIZABLE, CollectionSize.ANY)
            .createTestSuite());

    return suite;
  }

  private static PersistentSet<String> createEmptyUnsortedSet() {
    // Currently there is no unsorted map, so we use a sorted map,
    // but only via the interface for unsorted maps.
    PersistentMap<String, Boolean> map = PathCopyingPersistentTreeMap.of();
    return PersistentSet.newSetFromMap(map);
  }

  @Override
  PersistentSet<String> createEmptySet() {
    return createEmptyUnsortedSet();
  }

  @Test
  public void testSerializationKeepsUnsortedSet() {
    // Deserialization must not turn the set into a sorted set because of its sorted map.
    PersistentSet<String> abc = SerializableTester.reserializeAndAssert(createSet("a", "b", "c"));
    assertThat(abc).isNotInstanceOf(PersistentSortedSet.class);
    assertThat(abc.addAndCopy("d")).isNotInstanceOf(PersistentSortedSet.class);

    PersistentSet<String> empty = SerializableTester.reserializeAndAssert(createEmptySet());
    assertThat(empty).isNotInstanceOf(PersistentSortedSet.class);
    assertThat(empty.addAndCopy("a")).containsExactly("a");
  }
}

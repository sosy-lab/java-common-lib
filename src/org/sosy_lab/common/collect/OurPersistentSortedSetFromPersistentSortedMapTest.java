// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2026 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common.collect;

import com.google.common.collect.testing.NavigableSetTestSuiteBuilder;
import com.google.common.collect.testing.TestStringSortedSetGenerator;
import com.google.common.collect.testing.features.CollectionFeature;
import com.google.common.collect.testing.features.CollectionSize;
import java.util.Arrays;
import java.util.SortedSet;
import junit.framework.JUnit4TestAdapter;
import junit.framework.Test;
import junit.framework.TestSuite;

/** Runs the general tests for {@link OurPersistentSortedSetFromPersistentSortedMap}. */
public class OurPersistentSortedSetFromPersistentSortedMapTest
    extends PersistentSortedSetTest.GeneralPersistentSortedSetTests {

  private static class PersistentSortedSetGenerator extends TestStringSortedSetGenerator {

    @Override
    protected SortedSet<String> create(String[] pElements) {
      return createEmptySortedSet().addAllAndCopy(Arrays.asList(pElements));
    }
  }

  public static Test suite() {
    TestSuite suite = new TestSuite();
    suite.addTest(new JUnit4TestAdapter(OurPersistentSortedSetFromPersistentSortedMapTest.class));

    suite.addTest(
        NavigableSetTestSuiteBuilder.using(new PersistentSortedSetGenerator())
            .named("OurPersistentSortedSetFromPersistentSortedMap")
            .withFeatures(
                CollectionFeature.KNOWN_ORDER,
                CollectionFeature.SERIALIZABLE_INCLUDING_VIEWS,
                CollectionSize.ANY)
            .createTestSuite());

    return suite;
  }

  private static PersistentSortedSet<String> createEmptySortedSet() {
    return PersistentSortedSet.newSetFromMap(PathCopyingPersistentTreeMap.<String, Boolean>of());
  }

  @Override
  PersistentSortedSet<String> createEmptySet() {
    return createEmptySortedSet();
  }
}

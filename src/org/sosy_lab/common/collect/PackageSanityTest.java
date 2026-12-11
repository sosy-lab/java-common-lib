// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2007-2020 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common.collect;

import com.google.common.testing.AbstractPackageSanityTests;
import org.sosy_lab.common.Classes;

public class PackageSanityTest extends AbstractPackageSanityTests {

  {
    setDistinctValues(
        PersistentLinkedList.class, PersistentLinkedList.of(), PersistentLinkedList.of("test"));
    @SuppressWarnings("unchecked")
    OurSortedMap<String, String> singletonMap =
        (PathCopyingPersistentTreeMap<String, String>)
            PathCopyingPersistentTreeMap.<String, String>of().putAndCopy("test", "test");
    setDistinctValues(
        OurSortedMap.class, OurSortedMap.EmptyImmutableOurSortedMap.of(), singletonMap);
    // The sets that are backed by maps need real maps, they do not work with dummy proxies.
    PersistentSortedMap<String, Boolean> emptyMap = PathCopyingPersistentTreeMap.of();
    PersistentSortedMap<String, Boolean> nonEmptyMap = emptyMap.putAndCopy("test", true);
    setDistinctValues(PersistentMap.class, emptyMap, nonEmptyMap);
    setDistinctValues(PersistentSortedMap.class, emptyMap, nonEmptyMap);
    ignoreClasses(Classes.IS_GENERATED);
  }
}

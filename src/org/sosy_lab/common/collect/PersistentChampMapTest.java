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

import com.google.common.collect.FluentIterable;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.collect.testing.MapTestSuiteBuilder;
import com.google.common.collect.testing.SampleElements;
import com.google.common.collect.testing.TestMapGenerator;
import com.google.common.collect.testing.TestStringMapGenerator;
import com.google.common.collect.testing.features.CollectionFeature;
import com.google.common.collect.testing.features.CollectionSize;
import com.google.common.collect.testing.features.MapFeature;
import com.google.common.testing.EqualsTester;
import com.google.common.testing.SerializableTester;
import com.google.errorprone.annotations.CanIgnoreReturnValue;
import com.google.errorprone.annotations.Var;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InvalidObjectException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.io.ObjectStreamConstants;
import java.io.Serializable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import junit.framework.JUnit4TestAdapter;
import junit.framework.TestSuite;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class PersistentChampMapTest {

  /**
   * A key with an arbitrarily chosen hash code, for creating all kinds of hash collisions. Keys are
   * equal if they have the same id, and keys with the same id must have the same hash. Each
   * instance counts how often its methods are called.
   */
  private static final class TestKey implements Comparable<TestKey>, Serializable {

    private static final long serialVersionUID = 6213447895231469870L;

    private final int id;
    private final int hash;

    private transient int hashCodeCalls = 0;
    private transient int equalsCalls = 0;

    TestKey(int pId, int pHash) {
      id = pId;
      hash = pHash;
    }

    @Override
    public int hashCode() {
      hashCodeCalls++;
      return hash;
    }

    @Override
    public boolean equals(@Nullable Object pObj) {
      equalsCalls++;
      if (!(pObj instanceof TestKey other) || id != other.id) {
        return false;
      }
      assertWithMessage("hash of equal keys").that(other.hash).isEqualTo(hash);
      return true;
    }

    @Override
    public int compareTo(TestKey pOther) {
      return Integer.compare(id, pOther.id);
    }

    @Override
    public String toString() {
      return id + "#" + Integer.toHexString(hash);
    }
  }

  /** Strategies for assigning hash codes to keys, from no collisions to only collisions. */
  private enum HashProfile {
    /** Small consecutive hash codes, as for example for {@link Integer}. */
    SEQUENTIAL,
    /** Hash codes that differ in all bits. */
    SPREAD,
    /** Always three keys have the same hash code. */
    SOME_EQUAL,
    /** Four different hash codes that differ only in the two bits that are used last. */
    HIGH_BITS_ONLY,
    /** All keys have the same hash code. */
    ALL_EQUAL;

    TestKey key(int id) {
      int hash =
          switch (this) {
            case SEQUENTIAL -> id;
            case SPREAD -> id * 0x9E3779B9;
            case SOME_EQUAL -> (id / 3) * 0x9E3779B9;
            case HIGH_BITS_ONLY -> (id << 30) | 0x2AAAAAAA;
            case ALL_EQUAL -> 0xCAFE4711;
          };
      return new TestKey(id, hash);
    }
  }

  /** Creation strategies of maps for the test suites of Guava. */
  private enum Creation {
    PUT_AND_COPY {
      @Override
      <K, V> Map<K, V> create(List<Map.Entry<K, V>> entries) {
        @Var PersistentMap<K, V> result = PersistentChampMap.of();
        for (Map.Entry<K, V> entry : entries) {
          result = result.putAndCopy(entry.getKey(), entry.getValue());
        }
        return result;
      }
    },

    COPY_OF {
      @Override
      <K, V> Map<K, V> create(List<Map.Entry<K, V>> entries) {
        Map<K, V> entryMap = new LinkedHashMap<>();
        for (Map.Entry<K, V> entry : entries) {
          entryMap.put(entry.getKey(), entry.getValue());
        }
        return PersistentChampMap.copyOf(entryMap);
      }
    },

    COLLECTOR {
      @Override
      <K, V> Map<K, V> create(List<Map.Entry<K, V>> entries) {
        return entries.stream()
            .collect(
                PersistentChampMap.toPersistentChampMap(Map.Entry::getKey, Map.Entry::getValue));
      }
    };

    abstract <K, V> Map<K, V> create(List<Map.Entry<K, V>> entries);
  }

  private static final class StringMapGenerator extends TestStringMapGenerator {

    private final Creation creation;

    StringMapGenerator(Creation pCreation) {
      creation = pCreation;
    }

    @Override
    protected Map<String, String> create(Map.Entry<String, String>[] pEntries) {
      return creation.create(Arrays.asList(pEntries));
    }
  }

  private static final class TestKeyMapGenerator implements TestMapGenerator<TestKey, String> {

    private final Creation creation;
    private final HashProfile profile;

    TestKeyMapGenerator(Creation pCreation, HashProfile pProfile) {
      creation = pCreation;
      profile = pProfile;
    }

    @Override
    public SampleElements<Map.Entry<TestKey, String>> samples() {
      return new SampleElements<>(
          Maps.immutableEntry(profile.key(0), "January"),
          Maps.immutableEntry(profile.key(1), "February"),
          Maps.immutableEntry(profile.key(2), "March"),
          Maps.immutableEntry(profile.key(3), "April"),
          Maps.immutableEntry(profile.key(4), "May"));
    }

    @Override
    public Map<TestKey, String> create(Object... pEntries) {
      List<Map.Entry<TestKey, String>> entries = new ArrayList<>();
      for (Object entry : pEntries) {
        @SuppressWarnings("unchecked")
        Map.Entry<TestKey, String> typedEntry = (Map.Entry<TestKey, String>) entry;
        entries.add(typedEntry);
      }
      return creation.create(entries);
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Map.Entry<TestKey, String>[] createArray(int pLength) {
      return new Map.Entry[pLength];
    }

    @Override
    public List<Map.Entry<TestKey, String>> order(
        List<Map.Entry<TestKey, String>> pInsertionOrder) {
      return pInsertionOrder;
    }

    @Override
    public TestKey[] createKeyArray(int pLength) {
      return new TestKey[pLength];
    }

    @Override
    public String[] createValueArray(int pLength) {
      return new String[pLength];
    }
  }

  public static junit.framework.Test suite() {
    TestSuite suite = new TestSuite();
    suite.addTest(new JUnit4TestAdapter(PersistentChampMapTest.class));

    for (Creation creation : Creation.values()) {
      suite.addTest(
          createSuite(new StringMapGenerator(creation), creation)
              .named("PersistentChampMap created with " + creation)
              .createTestSuite());

      for (HashProfile profile : HashProfile.values()) {
        suite.addTest(
            createSuite(new TestKeyMapGenerator(creation, profile), creation)
                .named("PersistentChampMap created with " + creation + " and hashes " + profile)
                .createTestSuite());
      }
    }

    return suite;
  }

  private static <K> MapTestSuiteBuilder<K, String> createSuite(
      TestMapGenerator<K, String> generator, Creation creation) {
    MapTestSuiteBuilder<K, String> builder =
        MapTestSuiteBuilder.using(generator)
            .withFeatures(CollectionFeature.SERIALIZABLE_INCLUDING_VIEWS, CollectionSize.ANY);
    if (creation == Creation.COLLECTOR) {
      // Collectors are stricter than the map itself.
      return builder.withFeatures(MapFeature.REJECTS_DUPLICATES_AT_CREATION);
    } else {
      return builder.withFeatures(MapFeature.ALLOWS_NULL_VALUES);
    }
  }

  private static final ImmutableList<String> VALUES = ImmutableList.of("a", "b", "c", "d");

  private @Nullable PersistentMap<TestKey, @Nullable String> map;

  @Before
  public void setUp() {
    map = PersistentChampMap.of();
  }

  @After
  public void tearDown() {
    map = null;
  }

  /** Create a key whose id is the same as the given hash. */
  private static TestKey key(int hash) {
    return new TestKey(hash, hash);
  }

  @SafeVarargs
  private static <K> PersistentChampMap<K, String> createMap(K... keys) {
    @Var PersistentMap<K, String> result = PersistentChampMap.of();
    for (K key : keys) {
      result = result.putAndCopy(key, "value");
    }
    return checked(result);
  }

  @CanIgnoreReturnValue
  private static <K, V extends @Nullable Object> PersistentChampMap<K, V> checked(Map<K, V> pMap) {
    assertThat(pMap).isInstanceOf(PersistentChampMap.class);
    PersistentChampMap<K, V> champMap = (PersistentChampMap<K, V>) pMap;
    champMap.checkAssertions();
    return champMap;
  }

  /** Check that a map is exactly the same as if it had been freshly created with the same keys. */
  private static <K> void checkCanonical(Map<K, String> pMap, List<K> expectedKeysInOrder) {
    PersistentChampMap<K, String> champMap = checked(pMap);
    assertThat(champMap.keySet()).containsExactlyElementsIn(expectedKeysInOrder).inOrder();

    @Var PersistentMap<K, String> freshMap = PersistentChampMap.of();
    for (K key : expectedKeysInOrder) {
      freshMap = freshMap.putAndCopy(key, champMap.get(key));
    }
    checked(freshMap);
    assertThat(champMap.equals(freshMap)).isTrue();
    assertThat(freshMap.equals(champMap)).isTrue();
    assertThat(freshMap.keySet()).containsExactlyElementsIn(expectedKeysInOrder).inOrder();
    new EqualsTester().addEqualityGroup(champMap, freshMap).testEquals();
  }

  @SuppressWarnings("ReferenceEquality") // identical values need to be handled specially
  private void put(TestKey key, @Nullable String value) {
    PersistentMap<TestKey, @Nullable String> oldMap = map;
    int oldMapSize = oldMap.size();
    String oldMapStr = oldMap.toString();

    map = map.putAndCopy(key, value);
    checked(map);

    assertThat(oldMap).hasSize(oldMapSize);
    assertThat(oldMap.toString()).isEqualTo(oldMapStr);

    assertThat(map).containsEntry(key, value);

    if (oldMap.containsKey(key)) {
      assertThat(map).hasSize(oldMap.size());

      if (oldMap.get(key) == value) {
        assertThat(map).isSameInstanceAs(oldMap);
      }

      if (Objects.equals(oldMap.get(key), value)) {
        assertThat(map.toString()).isEqualTo(oldMap.toString());
        new EqualsTester().addEqualityGroup(map, oldMap).testEquals();

      } else {
        assertThat(map).isNotEqualTo(oldMap);
      }

    } else {
      assertThat(map).hasSize(oldMap.size() + 1);
      assertThat(map).isNotEqualTo(oldMap);
    }
  }

  private void remove(TestKey key) {
    PersistentMap<TestKey, @Nullable String> oldMap = map;
    int oldMapSize = oldMap.size();
    String oldMapStr = oldMap.toString();

    map = map.removeAndCopy(key);
    checked(map);

    assertThat(oldMap).hasSize(oldMapSize);
    assertThat(oldMap.toString()).isEqualTo(oldMapStr);

    assertThat(map.containsKey(key)).isFalse();

    if (oldMap.containsKey(key)) {
      assertThat(map).hasSize(oldMap.size() - 1);
      assertThat(map).isNotEqualTo(oldMap);

    } else {
      assertThat(map).isSameInstanceAs(oldMap);
    }
  }

  @Test
  public void testEmpty() {
    assertThat(map.toString()).isEqualTo("{}");
    assertThat(map).isEmpty();
    assertThat(map).hasSize(0);
    assertThat(map.hashCode()).isEqualTo(0);
    assertThat(map).isSameInstanceAs(PersistentChampMap.of());
    assertThat(map.empty()).isSameInstanceAs(map);
    assertThat(map.entrySet().iterator().hasNext()).isFalse();
    assertThrows(NoSuchElementException.class, () -> map.keySet().iterator().next());
    checked(map);
  }

  @Test
  public void testPutAndRemove() {
    for (HashProfile profile : HashProfile.values()) {
      for (int i = 0; i < 10; i++) {
        put(profile.key(i), "value" + i);
      }
      put(profile.key(3), "otherValue");
      put(profile.key(4), null);
      for (int i = 9; i >= 0; i--) {
        assertThat(map.get(profile.key(i)))
            .isEqualTo(i == 3 ? "otherValue" : i == 4 ? null : "value" + i);
        remove(profile.key(i + 10));
        remove(profile.key(i));
      }
      testEmpty();
    }
  }

  // random tests

  @Test
  public void testRandom() {
    for (HashProfile profile : HashProfile.values()) {
      for (long seed : new long[] {3987432434L, 42L, -1L}) {
        for (int operations : new int[] {4, 16, 64, 256, 3000}) {
          testRandom(profile, seed, operations);
        }
      }
    }
  }

  @SuppressWarnings("checkstyle:IllegalType") // HashMap is the reference implementation here
  private void testRandom(HashProfile profile, long seed, int operations) {
    String message = String.format("profile %s, seed %s, %s operations", profile, seed, operations);
    Random rnd = new Random(seed);
    HashMap<TestKey, @Nullable String> comparison = new HashMap<>();
    int keyRange = Math.max(2, operations / 2);
    // For long runs we skip the expensive checks in most steps.
    boolean checkEachStep = operations <= 256;

    for (int i = 0; i < operations; i++) {
      TestKey key = profile.key(rnd.nextInt(keyRange));

      if (rnd.nextInt(3) > 0) {
        String value = rnd.nextInt(8) == 0 ? null : VALUES.get(rnd.nextInt(VALUES.size()));
        if (checkEachStep) {
          put(key, value);
        } else {
          map = map.putAndCopy(key, value);
        }
        comparison.put(key, value);
      } else {
        if (checkEachStep) {
          remove(key);
        } else {
          map = map.removeAndCopy(key);
        }
        comparison.remove(key);
      }

      if (checkEachStep || i % 100 == 0) {
        checkEqualTo(message, comparison);
      }
    }
    checkEqualTo(message, comparison);

    // clear map
    List<TestKey> keys = new ArrayList<>(comparison.keySet());
    Collections.shuffle(keys, rnd);
    for (TestKey key : keys) {
      if (checkEachStep) {
        remove(key);
      } else {
        map = map.removeAndCopy(key);
      }
      comparison.remove(key);
      if (checkEachStep || comparison.size() % 100 == 0) {
        checkEqualTo(message, comparison);
      }
    }

    testEmpty();
  }

  private void checkEqualTo(String message, Map<TestKey, @Nullable String> comparison) {
    checked(map);
    // Call equals() directly, because we want to test exactly this method in both directions.
    assertWithMessage(message).that(map.equals(comparison)).isTrue();
    assertWithMessage(message).that(comparison.equals(map)).isTrue();
    assertWithMessage(message).that(map.hashCode()).isEqualTo(comparison.hashCode());
    assertWithMessage(message).that(map.isEmpty()).isEqualTo(comparison.isEmpty());
    assertWithMessage(message).that(map).hasSize(comparison.size());
    checkEqualTo(message, comparison.entrySet(), map.entrySet());
    checkEqualTo(message, comparison.keySet(), map.keySet());
    checkEqualTo(message, comparison.values(), map.values());

    for (Map.Entry<TestKey, @Nullable String> entry : comparison.entrySet()) {
      assertWithMessage(message).that(map.containsKey(entry.getKey())).isTrue();
      assertWithMessage(message).that(map.get(entry.getKey())).isEqualTo(entry.getValue());
    }

    List<Map.Entry<TestKey, @Nullable String>> entries = new ArrayList<>();
    map.forEach((key, value) -> entries.add(Maps.immutableEntry(key, value)));
    assertWithMessage(message).that(entries).containsExactlyElementsIn(map.entrySet()).inOrder();
    assertWithMessage(message)
        .that(map.values())
        .containsExactlyElementsIn(Lists.transform(entries, Map.Entry::getValue))
        .inOrder();
    assertWithMessage(message)
        .that(map.keySet())
        .containsExactlyElementsIn(Lists.transform(entries, Map.Entry::getKey))
        .inOrder();
  }

  private static <T> void checkEqualTo(String message, Set<T> comparison, Set<T> set) {
    assertWithMessage(message).that(set.equals(comparison)).isTrue();
    assertWithMessage(message).that(comparison.equals(set)).isTrue();
    assertWithMessage(message).that(set.hashCode()).isEqualTo(comparison.hashCode());
    checkEqualTo(message, (Collection<T>) comparison, (Collection<T>) set);
  }

  private static <T> void checkEqualTo(
      String message, Collection<T> comparison, Collection<T> collection) {
    // equals() and hashCode() is undefined for Collections
    assertWithMessage(message).that(collection.isEmpty()).isEqualTo(comparison.isEmpty());
    assertWithMessage(message).that(collection).hasSize(comparison.size());
    assertWithMessage(message).that(collection).containsExactlyElementsIn(comparison);
  }

  @Test
  public void testCanonicalForm() {
    for (HashProfile profile : HashProfile.values()) {
      for (int size : new int[] {1, 2, 3, 10, 100, 1000}) {
        Random rnd = new Random(size);
        String message = String.format("profile %s, size %s", profile, size);

        List<TestKey> keys = new ArrayList<>();
        for (int i = 0; i < size; i++) {
          keys.add(profile.key(i));
        }
        List<TestKey> otherKeys = new ArrayList<>();
        for (int i = size; i < 2 * size; i++) {
          otherKeys.add(profile.key(i));
        }

        @Var PersistentMap<TestKey, String> map1 = PersistentChampMap.of();
        for (TestKey key : keys) {
          map1 = map1.putAndCopy(key, "value");
        }

        // different order of insertions
        Collections.shuffle(keys, rnd);
        @Var PersistentMap<TestKey, String> map2 = PersistentChampMap.of();
        for (TestKey key : keys) {
          map2 = map2.putAndCopy(key, "value");
        }

        // with additional insertions and removals in between
        List<TestKey> allKeys = new ArrayList<>(keys);
        allKeys.addAll(otherKeys);
        Collections.shuffle(allKeys, rnd);
        @Var PersistentMap<TestKey, String> map3 = PersistentChampMap.of();
        for (TestKey key : allKeys.subList(0, size)) {
          map3 = map3.putAndCopy(key, "value");
        }
        for (TestKey key : otherKeys) {
          map3 = map3.removeAndCopy(key);
        }
        for (TestKey key : allKeys.subList(size, 2 * size)) {
          map3 = map3.putAndCopy(key, "value");
        }
        Collections.shuffle(otherKeys, rnd);
        for (TestKey key : otherKeys) {
          map3 = map3.removeAndCopy(key);
        }

        assertWithMessage(message).that(map2.hashCode()).isEqualTo(map1.hashCode());
        assertWithMessage(message).that(map3.hashCode()).isEqualTo(map1.hashCode());
        checked(map1);
        checked(map2);
        checked(map3);
        assertWithMessage(message).that(map1.equals(map2)).isTrue();
        assertWithMessage(message).that(map2.equals(map1)).isTrue();
        assertWithMessage(message).that(map1.equals(map3)).isTrue();
        assertWithMessage(message).that(map3.equals(map1)).isTrue();
        assertWithMessage(message).that(map2.equals(map3)).isTrue();
        assertWithMessage(message).that(map3.equals(map2)).isTrue();
        new EqualsTester()
            .addEqualityGroup(map1, map2, map3)
            .addEqualityGroup(map1.putAndCopy(keys.get(0), "otherValue"))
            .addEqualityGroup(map1.removeAndCopy(keys.get(0)).putAndCopy(otherKeys.get(0), "value"))
            .testEquals();
      }
    }
  }

  @Test
  public void testDeterministicIteration() {
    for (HashProfile profile : HashProfile.values()) {
      List<List<TestKey>> iterationOrders = new ArrayList<>();
      for (int run = 0; run < 2; run++) {
        Random rnd = new Random(1234);
        @Var PersistentMap<TestKey, String> testMap = PersistentChampMap.of();
        for (int i = 0; i < 500; i++) {
          TestKey key = profile.key(rnd.nextInt(100));
          testMap = rnd.nextBoolean() ? testMap.putAndCopy(key, "") : testMap.removeAndCopy(key);
        }
        ImmutableList<TestKey> keys = ImmutableList.copyOf(testMap.keySet());
        iterationOrders.add(keys);

        // All ways of iterating are consistent.
        assertThat(Collections3.transformedImmutableListCopy(testMap.entrySet(), Map.Entry::getKey))
            .containsExactlyElementsIn(keys)
            .inOrder();
        assertThat(testMap.values()).hasSize(keys.size());
        List<TestKey> forEachKeys = new ArrayList<>();
        testMap.forEach((key, value) -> forEachKeys.add(key));
        assertThat(forEachKeys).containsExactlyElementsIn(keys).inOrder();
      }
      assertWithMessage("profile %s", profile)
          .that(iterationOrders.get(1))
          .containsExactlyElementsIn(iterationOrders.get(0))
          .inOrder();
    }
  }

  // tests for specific shapes of the tree (with 5 bits per level, starting with the lowest bits)

  @Test
  public void testSharedPrefixesOnSeveralLevels() {
    // Lowest 5 bits are 0 for 64, 32768, and 65536, and 31 for the others.
    // 32768 and 65536 differ only from bit 15 on.
    ImmutableList<TestKey> expected =
        ImmutableList.of(key(64), key(32768), key(65536), key(63), key(Integer.MAX_VALUE));

    checkCanonical(
        createMap(key(63), key(64), key(32768), key(Integer.MAX_VALUE), key(65536)), expected);
    checkCanonical(
        createMap(key(65536), key(Integer.MAX_VALUE), key(32768), key(64), key(63)), expected);
  }

  @Test
  public void testRemoveNextToSubNode() {
    put(key(1), "value");
    put(key(2), "value");
    put(key(32769), "value"); // same lowest 15 bits as 1
    checkCanonical(map, ImmutableList.of(key(2), key(1), key(32769)));

    remove(key(2));
    checkCanonical(map, ImmutableList.of(key(1), key(32769)));

    remove(key(32769));
    checkCanonical(map, ImmutableList.of(key(1)));
  }

  @Test
  public void testRemoveBelowRoot() {
    put(key(1), "value");
    put(key(2), "value");
    put(key(65), "value");
    put(key(66), "value");
    checkCanonical(map, ImmutableList.of(key(1), key(65), key(2), key(66)));

    put(key(32769), "value");
    checkCanonical(map, ImmutableList.of(key(65), key(1), key(32769), key(2), key(66)));

    remove(key(66));
    checkCanonical(map, ImmutableList.of(key(2), key(65), key(1), key(32769)));

    // 32769 moves up two levels and is then in a lower branch than 65
    remove(key(1));
    checkCanonical(map, ImmutableList.of(key(2), key(32769), key(65)));
  }

  @Test
  public void testSubNodeCollapsesIntoRoot() {
    for (int toRemove : new int[] {0b1, 0b1_00001}) {
      map = PersistentChampMap.of();
      put(key(0b1), "value");
      put(key(0b1_00001), "value");
      checkCanonical(map, ImmutableList.of(key(0b1), key(0b1_00001)));

      remove(key(toRemove));
      checkCanonical(map, ImmutableList.of(key(toRemove ^ 0b1_00000)));
    }
  }

  @Test
  public void testCollisionNodeCollapsesIntoRoot() {
    TestKey key1 = new TestKey(1, 0xCAFE4711);
    TestKey key2 = new TestKey(2, 0xCAFE4711);

    put(key1, "value");
    put(key2, "value");
    remove(key1);
    checkCanonical(map, ImmutableList.of(key2));

    put(key1, "value");
    remove(key1);
    checkCanonical(map, ImmutableList.of(key2));

    put(key1, "value");
    remove(key2);
    checkCanonical(map, ImmutableList.of(key1));
  }

  @Test
  public void testOrderInCollisionNode() {
    TestKey key1 = new TestKey(1, -1);
    TestKey key2 = new TestKey(2, -1);
    TestKey key3 = new TestKey(3, -1);

    PersistentChampMap<TestKey, String> map12 = createMap(key1, key2);
    PersistentChampMap<TestKey, String> map21 = createMap(key2, key1);
    assertThat(map12.keySet()).containsExactly(key1, key2).inOrder();
    assertThat(map21.keySet()).containsExactly(key2, key1).inOrder();
    assertThat(map12.equals(map21)).isTrue();
    assertThat(map21.equals(map12)).isTrue();

    PersistentChampMap<TestKey, String> map123 = createMap(key1, key2, key3);
    PersistentChampMap<TestKey, String> map321 = createMap(key3, key2, key1);
    assertThat(map123.keySet()).containsExactly(key1, key2, key3).inOrder();
    assertThat(map321.keySet()).containsExactly(key3, key2, key1).inOrder();
    assertThat(map123.equals(map321)).isTrue();
    assertThat(map321.equals(map123)).isTrue();

    new EqualsTester()
        .addEqualityGroup(map12, map21, map123.removeAndCopy(key3), map321.removeAndCopy(key3))
        .addEqualityGroup(map123, map321, map21.putAndCopy(key3, "value"))
        .addEqualityGroup(map123.putAndCopy(key2, "otherValue"))
        .addEqualityGroup(map321.putAndCopy(key2, null))
        .addEqualityGroup(createMap(key1, key3), createMap(key3, key1))
        .testEquals();
  }

  @Test
  public void testOrderInCollisionNodeAfterRemoval() {
    TestKey key1 = new TestKey(1, -1);
    TestKey key2 = new TestKey(2, -1);
    TestKey key3 = new TestKey(3, -1);
    TestKey key4 = new TestKey(4, -1);
    for (TestKey key : ImmutableList.of(key1, key2, key3, key4)) {
      put(key, "value");
    }

    // Removing keeps the order of the remaining entries, and new entries are added at the end.
    remove(key2);
    assertThat(map.keySet()).containsExactly(key1, key3, key4).inOrder();
    put(key2, "value");
    assertThat(map.keySet()).containsExactly(key1, key3, key4, key2).inOrder();
    remove(key1);
    assertThat(map.keySet()).containsExactly(key3, key4, key2).inOrder();
    remove(key2);
    assertThat(map.keySet()).containsExactly(key3, key4).inOrder();
    put(key1, "value");
    assertThat(map.keySet()).containsExactly(key3, key4, key1).inOrder();
    // Replacing a value does not change the order.
    put(key3, "otherValue");
    assertThat(map.keySet()).containsExactly(key3, key4, key1).inOrder();
    assertThat(map.values()).containsExactly("otherValue", "value", "value").inOrder();
  }

  @Test
  public void testIterationWithSubNodesOnAllLevels() {
    // On each of the 7 levels, the node on the path of hash 0 has a second sub-node for the keys
    // whose hash differs from 0 on this level for the first time. All entries are in collision
    // nodes, so while the iterator is at the first entries, it needs to remember one node per
    // level.
    List<TestKey> keys = new ArrayList<>();
    @Var int id = 0;
    for (int level = 0; level < 7; level++) {
      keys.add(new TestKey(id++, 1 << (5 * level)));
      keys.add(new TestKey(id++, 1 << (5 * level)));
    }
    keys.add(new TestKey(id++, 0));
    keys.add(new TestKey(id++, 0));
    for (TestKey key : keys) {
      put(key, "value" + key.id);
    }

    // Sub-nodes are iterated in the order of their branches, and the keys with hash 0 are in
    // branch 0 on all levels, so they come first, followed by the keys from the deepest level on.
    List<TestKey> expectedKeys = new ArrayList<>();
    for (int i = keys.size() - 2; i >= 0; i -= 2) {
      expectedKeys.add(keys.get(i));
      expectedKeys.add(keys.get(i + 1));
    }
    assertThat(map.keySet()).containsExactlyElementsIn(expectedKeys).inOrder();
    assertThat(Collections3.transformedImmutableListCopy(map.entrySet(), Map.Entry::getKey))
        .containsExactlyElementsIn(expectedKeys)
        .inOrder();
    assertThat(map.values())
        .containsExactlyElementsIn(
            Collections3.transformedImmutableListCopy(expectedKeys, key -> "value" + key.id))
        .inOrder();
    List<TestKey> forEachKeys = new ArrayList<>();
    map.forEach((key, value) -> forEachKeys.add(key));
    assertThat(forEachKeys).containsExactlyElementsIn(expectedKeys).inOrder();
  }

  @Test
  public void testCollisionNodeWithNeighbor() {
    // The third key differs from the colliding keys on the first, on a middle, or on the last
    // level, and the hashes may or may not have the highest bits set.
    for (int collidingHash : new int[] {0, 0xCAFE4711}) {
      for (int differingBit : new int[] {1, 1 << 15, 1 << 30, 1 << 31}) {
        TestKey collidingKey1 = new TestKey(1, collidingHash);
        TestKey collidingKey2 = new TestKey(2, collidingHash);
        TestKey otherKey = new TestKey(3, collidingHash ^ differingBit);
        // whether otherKey is in a lower branch than the colliding keys
        boolean otherFirst = (collidingHash & differingBit) != 0;

        map = PersistentChampMap.of();
        put(collidingKey1, "value");
        put(collidingKey2, "value");
        put(otherKey, "value");
        // The other key is stored in a node above the collision node.
        checkCanonical(map, ImmutableList.of(otherKey, collidingKey1, collidingKey2));
        PersistentMap<TestKey, @Nullable String> fullMap = map;

        remove(otherKey);
        checkCanonical(map, ImmutableList.of(collidingKey1, collidingKey2));

        map = fullMap;
        remove(collidingKey1);
        checkCanonical(
            map,
            otherFirst
                ? ImmutableList.of(otherKey, collidingKey2)
                : ImmutableList.of(collidingKey2, otherKey));

        map = fullMap;
        remove(collidingKey2);
        checkCanonical(
            map,
            otherFirst
                ? ImmutableList.of(otherKey, collidingKey1)
                : ImmutableList.of(collidingKey1, otherKey));
      }
    }
  }

  @Test
  public void testHighestBits() {
    // These keys differ only in the two highest bits, which includes the sign bit.
    put(key(Integer.MIN_VALUE), "value");
    put(key(1073741824), "value");
    checkCanonical(map, ImmutableList.of(key(1073741824), key(Integer.MIN_VALUE)));

    put(key(0), "value");
    put(key(-1073741824), "value");
    checkCanonical(
        map, ImmutableList.of(key(0), key(1073741824), key(Integer.MIN_VALUE), key(-1073741824)));

    remove(key(0));
    remove(key(Integer.MIN_VALUE));
    checkCanonical(map, ImmutableList.of(key(1073741824), key(-1073741824)));

    remove(key(1073741824));
    checkCanonical(map, ImmutableList.of(key(-1073741824)));
  }

  @Test
  public void testFullNodes() {
    List<TestKey> keys = new ArrayList<>();
    for (int i = 0; i < 32; i++) {
      keys.add(key(i));
    }
    for (TestKey key : keys) {
      put(key, "value");
    }
    checkCanonical(map, keys);

    // replace each entry of the root by a full sub-node
    for (int i = 32; i < 1024; i++) {
      keys.add(key(i));
      put(key(i), "value");
    }
    assertThat(map.keySet()).containsExactlyElementsIn(keys);
    assertThat(map.keySet().iterator().next()).isEqualTo(key(0));

    for (int i = 32; i < 1024; i++) {
      remove(key(i));
    }
    checkCanonical(map, keys.subList(0, 32));
  }

  @Test
  @SuppressWarnings("TruthGetOrDefault") // getOrDefault is under test here
  public void testNullValueInCollisionNode() {
    TestKey key1 = new TestKey(1, 42);
    TestKey key2 = new TestKey(2, 42);
    TestKey key3 = new TestKey(3, 42);
    put(key1, "value");
    put(key2, null);
    put(key3, "value");

    assertThat(map.containsKey(key2)).isTrue();
    assertThat(map.get(key2)).isNull();
    assertThat(map.getOrDefault(key2, "default")).isNull();
    assertThat(map.containsValue(null)).isTrue();
    assertThat(map.toString()).isEqualTo("{1#2a=value, 2#2a=null, 3#2a=value}");

    remove(key3);
    remove(key1);

    assertThat(map).hasSize(1);
    assertThat(map.containsKey(key2)).isTrue();
    assertThat(map.get(key2)).isNull();
    assertThat(map.getOrDefault(key2, "default")).isNull();
    assertThat(map.getOrDefault(key1, "default")).isEqualTo("default");
    PersistentMap<TestKey, @Nullable String> freshMap =
        PersistentChampMap.<TestKey, @Nullable String>of().putAndCopy(key2, null);
    assertThat(map.equals(freshMap)).isTrue();
    assertThat(freshMap.equals(map)).isTrue();
    new EqualsTester()
        .addEqualityGroup(map, Collections.singletonMap(key2, null))
        .addEqualityGroup(map.putAndCopy(key2, "value"), ImmutableMap.of(key2, "value"))
        .addEqualityGroup(map.empty(), ImmutableMap.of())
        .testEquals();
  }

  @Test
  public void testReplacingValuesWithIdenticalObjects() {
    for (HashProfile profile : HashProfile.values()) {
      for (int i = 0; i < 50; i++) {
        put(profile.key(i), i % 10 == 0 ? null : "value" + i);
      }
      PersistentMap<TestKey, @Nullable String> oldMap = map;
      for (Map.Entry<TestKey, @Nullable String> entry : oldMap.entrySet()) {
        // use a different key object
        put(profile.key(entry.getKey().id), entry.getValue());
        assertThat(map).isSameInstanceAs(oldMap);
      }
      map = map.empty();
    }
  }

  @Test
  public void testOldVersionsAreUnaffected() {
    for (HashProfile profile : HashProfile.values()) {
      map = PersistentChampMap.of();
      Map<TestKey, @Nullable String> comparison = new LinkedHashMap<>();
      for (int i = 0; i < 200; i++) {
        map = map.putAndCopy(profile.key(i), "value");
        comparison.put(profile.key(i), "value");
      }
      PersistentMap<TestKey, @Nullable String> insertedMap = map;
      ImmutableMap<TestKey, @Nullable String> insertedComparison = ImmutableMap.copyOf(comparison);

      for (int i = 0; i < 200; i++) {
        map = map.putAndCopy(profile.key(i), "otherValue");
        comparison.put(profile.key(i), "otherValue");
      }
      PersistentMap<TestKey, @Nullable String> updatedMap = map;
      ImmutableMap<TestKey, @Nullable String> updatedComparison = ImmutableMap.copyOf(comparison);
      checkEqualTo(profile.toString(), updatedComparison);

      for (int i = 0; i < 200; i++) {
        map = map.removeAndCopy(profile.key(i));
      }
      testEmpty();

      map = insertedMap;
      checkEqualTo(profile.toString(), insertedComparison);
      map = updatedMap;
      checkEqualTo(profile.toString(), updatedComparison);
    }
  }

  // contract tests

  @Test
  public void testEquals() {
    ImmutableMap<String, String> content = ImmutableMap.of("a", "1", "b", "2", "c", "3");
    ImmutableMap<String, String> otherValues = ImmutableMap.of("a", "1", "b", "2", "c", "4");
    ImmutableMap<String, String> otherKeys = ImmutableMap.of("a", "1", "b", "2", "d", "3");
    ImmutableMap<String, String> smaller = ImmutableMap.of("a", "1", "b", "2");
    Map<String, @Nullable String> withNull = new LinkedHashMap<>(content);
    withNull.put("c", null);

    new EqualsTester()
        .addEqualityGroup(
            PersistentChampMap.copyOf(content),
            PersistentChampMap.copyOf(content),
            content,
            new TreeMap<>(content),
            PathCopyingPersistentTreeMap.copyOf(content),
            PersistentChampMap.copyOf(content).entrySet().stream()
                .collect(
                    PersistentChampMap.toPersistentChampMap(
                        Map.Entry::getKey, Map.Entry::getValue)))
        .addEqualityGroup(
            PersistentChampMap.copyOf(otherValues),
            otherValues,
            PathCopyingPersistentTreeMap.copyOf(otherValues))
        .addEqualityGroup(
            PersistentChampMap.copyOf(otherKeys),
            otherKeys,
            PathCopyingPersistentTreeMap.copyOf(otherKeys))
        .addEqualityGroup(
            PersistentChampMap.copyOf(smaller),
            smaller,
            PathCopyingPersistentTreeMap.copyOf(smaller))
        .addEqualityGroup(
            PersistentChampMap.copyOf(withNull),
            withNull,
            PathCopyingPersistentTreeMap.copyOf(withNull))
        .addEqualityGroup(PersistentChampMap.of(), ImmutableMap.of(), PersistentChampMap.of())
        .testEquals();

    new EqualsTester()
        .addEqualityGroup(
            PersistentChampMap.copyOf(content).entrySet(),
            PersistentChampMap.copyOf(new TreeMap<>(content).descendingMap()).entrySet(),
            content.entrySet())
        .addEqualityGroup(PersistentChampMap.copyOf(otherValues).entrySet())
        .addEqualityGroup(
            PersistentChampMap.copyOf(content).keySet(),
            PersistentChampMap.copyOf(otherValues).keySet(),
            content.keySet())
        .addEqualityGroup(PersistentChampMap.copyOf(otherKeys).keySet(), otherKeys.keySet())
        .testEquals();
  }

  @Test
  @SuppressWarnings({"checkstyle:IllegalType", "EqualsIncompatibleType"}) // intended
  public void testEqualsWithIncompatibleMaps() {
    PersistentMap<TestKey, String> testMap = createMap(key(1), key(2));

    Map<@Nullable TestKey, String> mapWithNullKey = new HashMap<>();
    mapWithNullKey.put(key(1), "value");
    mapWithNullKey.put(null, "value");
    assertThat(testMap.equals(mapWithNullKey)).isFalse();
    assertThat(mapWithNullKey.equals(testMap)).isFalse();

    // TreeMap throws ClassCastException when asked for a key of the wrong type.
    Map<String, String> mapWithIncomparableKeys = new TreeMap<>();
    mapWithIncomparableKeys.put("1", "value");
    mapWithIncomparableKeys.put("2", "value");
    assertThat(testMap.equals(mapWithIncomparableKeys)).isFalse();
    assertThat(mapWithIncomparableKeys.equals(testMap)).isFalse();

    // A map may also reject keys with a NullPointerException.
    ImmutableMap<TestKey, String> content = ImmutableMap.copyOf(testMap);
    Map<TestKey, String> mapThatRejectsKeys =
        new AbstractMap<>() {
          @Override
          public ImmutableSet<Map.Entry<TestKey, String>> entrySet() {
            return content.entrySet();
          }

          @Override
          public String get(Object pKey) {
            throw new NullPointerException();
          }
        };
    assertThat(mapThatRejectsKeys).hasSize(testMap.size());
    assertThat(testMap.equals(mapThatRejectsKeys)).isFalse();

    assertThat(testMap.equals(null)).isFalse();
    Object notAMap = "{1#1=value, 2#2=value}";
    assertThat(testMap.equals(notAMap)).isFalse();
  }

  @Test
  public void testEqualsWithSameSizeAndSameHashOfKeySet() {
    // For these maps, equals() cannot stop after comparing size and hash of the key set.
    // The first two maps have their keys in different branches of the root.
    PersistentMap<TestKey, String> map14 = createMap(key(1), key(4));
    PersistentMap<TestKey, String> map23 = createMap(key(2), key(3));
    assertThat(map14.keySet().hashCode()).isEqualTo(map23.keySet().hashCode());
    assertThat(map14.equals(map23)).isFalse();
    assertThat(map23.equals(map14)).isFalse();

    // Same hashes and thus the same positions in the tree, but different keys,
    // so these maps cannot be distinguished without comparing the keys.
    PersistentMap<TestKey, String> singletonMap1 = createMap(new TestKey(1, 7));
    PersistentMap<TestKey, String> singletonMap2 = createMap(new TestKey(2, 7));
    assertThat(singletonMap1.equals(singletonMap2)).isFalse();
    assertThat(singletonMap2.equals(singletonMap1)).isFalse();

    PersistentMap<TestKey, String> collidingMap12 = createMap(new TestKey(1, 7), new TestKey(2, 7));
    PersistentMap<TestKey, String> collidingMap13 = createMap(new TestKey(1, 7), new TestKey(3, 7));
    assertThat(collidingMap12.equals(collidingMap13)).isFalse();
    assertThat(collidingMap13.equals(collidingMap12)).isFalse();

    new EqualsTester()
        .addEqualityGroup(map14)
        .addEqualityGroup(map23)
        .addEqualityGroup(singletonMap1)
        .addEqualityGroup(singletonMap2)
        .addEqualityGroup(collidingMap12)
        .addEqualityGroup(collidingMap13)
        .testEquals();
  }

  private static void resetCounters(TestKey... keys) {
    for (TestKey key : keys) {
      key.hashCodeCalls = 0;
      key.equalsCalls = 0;
    }
  }

  @Test
  public void testEqualsWithDifferentHashOfKeySetNeedsNoCallsOnKeys() {
    // Both keys are at the same position in the tree, only the hash of the key set differs.
    TestKey key1 = key(1);
    TestKey key33 = key(33);
    PersistentMap<TestKey, String> map1 = createMap(key1);
    PersistentMap<TestKey, String> map33 = createMap(key33);
    resetCounters(key1, key33);

    assertThat(map1.equals(map33)).isFalse();
    assertThat(map33.equals(map1)).isFalse();
    for (TestKey key : ImmutableList.of(key1, key33)) {
      assertThat(key.equalsCalls).isEqualTo(0);
      assertThat(key.hashCodeCalls).isEqualTo(0);
    }
  }

  @Test
  public void testHashCodeOfKeySetNeedsNoCallsOnKeys() {
    TestKey[] keys = {key(1), key(2), new TestKey(3, 2), key(34)};
    PersistentMap<TestKey, String> testMap = createMap(keys);
    resetCounters(keys);

    assertThat(testMap.keySet().hashCode()).isEqualTo(1 + 2 + 2 + 34);
    for (TestKey key : keys) {
      assertThat(key.hashCodeCalls).isEqualTo(0);
    }
  }

  @Test
  public void testEqualsOfEntrySetsNeedsNoHashCodes() {
    TestKey[] keys1 = {key(1), key(2), new TestKey(3, 2), key(34)};
    TestKey[] keys2 = {key(1), key(2), new TestKey(3, 2), key(34)};
    PersistentMap<TestKey, String> map1 = createMap(keys1);
    PersistentMap<TestKey, String> map2 = createMap(keys2);
    PersistentMap<TestKey, String> map2WithOtherValue = map2.putAndCopy(keys2[3], "other");
    resetCounters(keys1);
    resetCounters(keys2);

    // Entry sets of this class are compared like the maps, without a lookup for each entry.
    assertThat(map1.entrySet().equals(map2.entrySet())).isTrue();
    assertThat(map1.entrySet().equals(map2WithOtherValue.entrySet())).isFalse();
    for (TestKey key : keys1) {
      assertThat(key.hashCodeCalls).isEqualTo(0);
    }
    for (TestKey key : keys2) {
      assertThat(key.hashCodeCalls).isEqualTo(0);
    }
    // The keys were actually compared, once in each of the two comparisons.
    assertThat(keys1[0].equalsCalls + keys2[0].equalsCalls).isEqualTo(2);
  }

  @Test
  public void testIdenticalKeyObjectNeedsNoEquals() {
    // one key directly in the root, two in a sub-node, and two in a collision node
    TestKey[] keys = {key(1), key(2), key(34), new TestKey(3, 4), new TestKey(4, 4)};
    PersistentMap<TestKey, String> testMap = createMap(keys);
    resetCounters(keys);

    for (TestKey key : keys) {
      assertThat(testMap.get(key)).isEqualTo("value");
      assertThat(testMap.containsKey(key)).isTrue();
      assertThat(testMap.putAndCopy(key, "otherValue")).hasSize(5);
      assertThat(testMap.putAndCopy(key, "value")).isSameInstanceAs(testMap);
      assertThat(testMap.removeAndCopy(key)).hasSize(4);
    }
    for (TestKey key : keys) {
      // The second key of the collision node is compared with the first one, which is stored
      // before it, in each of the five operations. All other keys are found by identity.
      assertWithMessage("equals() calls for %s", key)
          .that(key.equalsCalls)
          .isEqualTo(key.id == 4 ? 5 : 0);
    }
  }

  @Test
  public void testHashCode() {
    PersistentMap<TestKey, @Nullable String> testMap =
        PersistentChampMap.<TestKey, @Nullable String>of()
            .putAndCopy(new TestKey(1, 42), "value")
            .putAndCopy(new TestKey(2, 42), null)
            .putAndCopy(new TestKey(3, 43), "value");

    int expected = (42 ^ "value".hashCode()) + 42 + (43 ^ "value".hashCode());
    assertThat(testMap.hashCode()).isEqualTo(expected);
    assertThat(testMap.entrySet().hashCode()).isEqualTo(expected);
    assertThat(testMap.keySet().hashCode()).isEqualTo(42 + 42 + 43);

    // A map with hash 0 that is not empty.
    assertThat(PersistentChampMap.of().putAndCopy(new TestKey(1, 0), null).hashCode()).isEqualTo(0);
  }

  @Test
  public void testHashCodeIsCached() {
    ImmutableList<TestKey> keys = ImmutableList.of(new TestKey(1, 42), new TestKey(2, 43));
    PersistentMap<TestKey, String> testMap = createMap(keys.get(0), keys.get(1));
    checkHashCodeIsCached(testMap, keys, (42 ^ "value".hashCode()) + (43 ^ "value".hashCode()));

    // The hash of a map is 0 if each key has the same hash as its value.
    ImmutableList<TestKey> keysWithHashOfValue =
        ImmutableList.of(new TestKey(1, "value".hashCode()), new TestKey(2, "value".hashCode()));
    PersistentMap<TestKey, String> mapWithHashZero =
        createMap(keysWithHashOfValue.get(0), keysWithHashOfValue.get(1));
    checkHashCodeIsCached(mapWithHashZero, keysWithHashOfValue, 0);
  }

  private static void checkHashCodeIsCached(
      PersistentMap<TestKey, String> testMap, List<TestKey> keysOfMap, int expectedHashCode) {
    keysOfMap.forEach(key -> key.hashCodeCalls = 0);
    assertThat(testMap.hashCode()).isEqualTo(expectedHashCode);
    for (TestKey key : keysOfMap) {
      // ensures that the given objects are those in the map
      assertThat(key.hashCodeCalls).isEqualTo(1);
    }

    assertThat(testMap.hashCode()).isEqualTo(expectedHashCode);
    assertThat(testMap.entrySet().hashCode()).isEqualTo(expectedHashCode);
    for (TestKey key : keysOfMap) {
      assertThat(key.hashCodeCalls).isEqualTo(1);
    }
  }

  @Test
  public void testNullArguments() {
    put(key(1), "value");

    assertThrows(NullPointerException.class, () -> map.putAndCopy(null, "value"));
    assertThrows(NullPointerException.class, () -> map.removeAndCopy(null));
    assertThrows(NullPointerException.class, () -> map.get(null));
    assertThrows(NullPointerException.class, () -> map.getOrDefault(null, "value"));
    assertThrows(NullPointerException.class, () -> map.containsKey(null));
    assertThrows(NullPointerException.class, () -> map.forEach(null));
    assertThrows(NullPointerException.class, () -> map.empty().forEach(null));
    assertThrows(NullPointerException.class, () -> map.keySet().contains(null));
    assertThrows(
        NullPointerException.class,
        () ->
            map.entrySet()
                .contains(Collections.singletonMap(null, "value").entrySet().iterator().next()));
    assertThrows(NullPointerException.class, () -> PersistentChampMap.copyOf(null));
    assertThrows(
        NullPointerException.class,
        () -> PersistentChampMap.copyOf(Collections.singletonMap(null, "value")));

    // null is allowed as value
    assertThat(map.containsValue(null)).isFalse();
    assertThat(map.entrySet().contains(Maps.immutableEntry(key(1), null))).isFalse();
    assertThat(map.entrySet().contains(null)).isFalse();
    put(key(1), null);
    assertThat(map.containsValue(null)).isTrue();
    assertThat(map.entrySet().contains(Maps.immutableEntry(key(1), null))).isTrue();
    assertThat(map.entrySet().contains(Maps.immutableEntry(key(2), null))).isFalse();
    assertThat(map.getOrDefault(key(2), null)).isNull();
    assertThat(PersistentChampMap.copyOf(Collections.singletonMap(key(1), null))).isEqualTo(map);
  }

  @Test
  @SuppressWarnings({"deprecation", "DoNotCall"})
  public void testModifyingMethods() {
    put(key(1), "value");

    assertThrows(UnsupportedOperationException.class, () -> map.put(key(2), "value"));
    assertThrows(UnsupportedOperationException.class, () -> map.remove(key(1)));
    assertThrows(UnsupportedOperationException.class, () -> map.clear());
    assertThrows(UnsupportedOperationException.class, () -> map.keySet().remove(key(1)));
    assertThrows(UnsupportedOperationException.class, () -> map.keySet().clear());
    assertThrows(UnsupportedOperationException.class, () -> map.entrySet().clear());
    assertThrows(UnsupportedOperationException.class, () -> map.values().clear());
    assertThrows(
        UnsupportedOperationException.class,
        () -> map.entrySet().iterator().next().setValue("otherValue"));
    assertThat(map).containsExactly(key(1), "value");
  }

  @Test
  public void testEntrySetContains() {
    PersistentMap<String, Integer> first =
        PersistentChampMap.<String, Integer>of().putAndCopy("c", 3).putAndCopy("d", 4);
    PersistentMap<String, Integer> second =
        PersistentChampMap.<String, Integer>of().putAndCopy("b", 2).putAndCopy("c", 3);

    // Here we want to test the containsAll method, does we call it explicitly
    // instead of letting Truth check containment (which is not guaranteed to call containsAll).
    assertThat(second.entrySet().containsAll(first.entrySet())).isFalse();
    assertThat(first.entrySet().containsAll(second.entrySet())).isFalse();
    assertThat(first.entrySet().containsAll(first.removeAndCopy("c").entrySet())).isTrue();
    assertThat(first.entrySet().contains(Maps.immutableEntry("c", 4))).isFalse();
    Object notAnEntry = "c";
    assertThat(first.entrySet().contains(notAnEntry)).isFalse();
  }

  @Test
  public void testRemovingMissingKey() {
    for (HashProfile profile : HashProfile.values()) {
      for (int i = 0; i < 20; i++) {
        put(profile.key(i), "value");
      }
      for (int i = 20; i < 100; i++) {
        assertWithMessage("Removing missing key should produce same map")
            .that(map.removeAndCopy(profile.key(i)))
            .isSameInstanceAs(map);
      }
      map = map.empty();
      assertThat(map.removeAndCopy(profile.key(1))).isSameInstanceAs(map);
    }
  }

  @Test
  @SuppressWarnings("checkstyle:IllegalInstantiation")
  public void testSettingIdenticalObjects() {
    String k1 = new String("key");
    String k2 = new String("key");
    String v1 = new String("value");
    String v2 = new String("value");
    PersistentMap<String, String> stringMap =
        PersistentChampMap.<String, String>of()
            .putAndCopy("a", "")
            .putAndCopy("b", "")
            .putAndCopy(k1, v1)
            .putAndCopy("y", "")
            .putAndCopy("z", "");

    assertWithMessage("Reinserting same k/v pair should produce same map")
        .that(stringMap.putAndCopy(k1, v1))
        .isSameInstanceAs(stringMap);

    assertWithMessage("Reinserting same value should produce same map")
        .that(stringMap.putAndCopy(k2, v1))
        .isSameInstanceAs(stringMap);

    assertWithMessage("Inserting new value should produce map with new value")
        .that(stringMap.putAndCopy(k1, v2).get(k1))
        .isSameInstanceAs(v2);

    assertWithMessage("Inserting new k/v pair should keep old key")
        .that(
            FluentIterable.from(stringMap.putAndCopy(k2, v2).keySet())
                .filter(s -> s.length() > 1)
                .first()
                .get())
        .isSameInstanceAs(k1);
    assertWithMessage("Inserting new k/v pair should produce map with new value")
        .that(stringMap.putAndCopy(k2, v2).get(k2))
        .isSameInstanceAs(v2);
  }

  @Test
  public void testSettingIdenticalObjectsInCollisionNode() {
    TestKey k1 = new TestKey(1, 42);
    TestKey k2 = new TestKey(1, 42);
    put(new TestKey(0, 42), "value");
    put(k1, "value");
    put(new TestKey(2, 42), "value");

    put(k2, "otherValue");
    assertThat(map.keySet().stream().filter(key -> key.id == 1).findFirst().orElseThrow())
        .isSameInstanceAs(k1);
    assertThat(map.keySet()).containsExactly(new TestKey(0, 42), k1, new TestKey(2, 42)).inOrder();
  }

  @Test
  @SuppressWarnings("TruthGetOrDefault") // getOrDefault is under test here
  public void testNumberOfHashCodeCalls() {
    // All keys are in different branches of the root, except for the last two.
    ImmutableList<TestKey> keys = ImmutableList.of(key(1), key(2), key(3), key(4), key(4 + 32));
    for (TestKey key : keys) {
      put(key, "value");
    }
    PersistentMap<TestKey, @Nullable String> testMap = map;
    keys.forEach(key -> key.hashCodeCalls = 0);

    TestKey existingKey = key(2);
    TestKey missingKey = key(5);
    TestKey missingKeyWithClash = key(2 + 32);

    assertThat(testMap.get(existingKey)).isEqualTo("value");
    assertThat(existingKey.hashCodeCalls).isEqualTo(1);
    assertThat(testMap.get(missingKeyWithClash)).isNull();
    assertThat(missingKeyWithClash.hashCodeCalls).isEqualTo(1);
    assertThat(testMap.containsKey(existingKey)).isTrue();
    assertThat(existingKey.hashCodeCalls).isEqualTo(2);
    assertThat(testMap.getOrDefault(missingKey, "default")).isEqualTo("default");
    assertThat(missingKey.hashCodeCalls).isEqualTo(1);
    assertThat(testMap.removeAndCopy(existingKey)).hasSize(4);
    assertThat(existingKey.hashCodeCalls).isEqualTo(3);
    assertThat(testMap.removeAndCopy(key(4))).hasSize(4);
    assertThat(testMap.removeAndCopy(missingKey)).hasSize(5);
    assertThat(missingKey.hashCodeCalls).isEqualTo(2);
    assertThat(testMap.putAndCopy(existingKey, "otherValue")).hasSize(5);
    assertThat(existingKey.hashCodeCalls).isEqualTo(4);
    assertThat(testMap.putAndCopy(missingKey, "value")).hasSize(6);
    assertThat(missingKey.hashCodeCalls).isEqualTo(3);

    // Up to here no hash code of a key in the map was needed.
    for (TestKey key : keys) {
      assertThat(key.hashCodeCalls).isEqualTo(0);
    }
    assertThat(existingKey.equalsCalls).isEqualTo(4);
    assertThat(missingKey.equalsCalls).isEqualTo(0);

    // Only moving an existing entry into a new sub-node needs its hash code.
    assertThat(testMap.putAndCopy(missingKeyWithClash, "value")).hasSize(6);
    assertThat(missingKeyWithClash.hashCodeCalls).isEqualTo(2);
    assertThat(keys.get(1).hashCodeCalls).isEqualTo(1);
    assertThat(keys.get(0).hashCodeCalls).isEqualTo(0);
  }

  // serialization

  @Test
  public void testSerialization() {
    assertThat(SerializableTester.reserialize(map)).isSameInstanceAs(map);

    for (HashProfile profile : HashProfile.values()) {
      map = PersistentChampMap.of();
      for (int i = 0; i < 100; i++) {
        put(profile.key(i), i % 10 == 0 ? null : "value" + i);
      }

      PersistentMap<TestKey, @Nullable String> copy = SerializableTester.reserialize(map);
      new EqualsTester().addEqualityGroup(map, copy).testEquals();
      checked(copy);
      // also the order in collision nodes is kept
      assertThat(copy.keySet()).containsExactlyElementsIn(map.keySet()).inOrder();

      SerializableTester.reserializeAndAssert(map.keySet());
      SerializableTester.reserializeAndAssert(map.entrySet());
      assertThat(SerializableTester.reserialize(map.values()))
          .containsExactlyElementsIn(map.values())
          .inOrder();
    }
  }

  /** A key whose hash code is not the same in each JVM, like for enums. */
  private static final class UnstableHashKey implements Serializable {

    private static final long serialVersionUID = -8091722513455406273L;

    @SuppressWarnings("NonFinalStaticField") // simulates hash codes depending on the JVM instance
    private static int seed = 0;

    private final int id;

    UnstableHashKey(int pId) {
      id = pId;
    }

    @Override
    public int hashCode() {
      return id * 31 + seed;
    }

    @Override
    public boolean equals(@Nullable Object pObj) {
      return pObj instanceof UnstableHashKey other && id == other.id;
    }
  }

  private static byte[] serialize(Object obj) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
      out.writeObject(obj);
    }
    return bytes.toByteArray();
  }

  @SuppressWarnings("BanSerializableRead") // reads only data that was written by the tests
  private static Object deserialize(byte[] bytes) throws IOException, ClassNotFoundException {
    try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
      return in.readObject();
    }
  }

  @Test
  public void testSerializationWithChangedHashCodes() throws IOException, ClassNotFoundException {
    List<UnstableHashKey> keys = new ArrayList<>();
    for (int i = 0; i < 100; i++) {
      keys.add(new UnstableHashKey(i));
    }
    try {
      PersistentMap<UnstableHashKey, String> testMap =
          createMap(keys.toArray(new UnstableHashKey[0]));
      byte[] bytes = serialize(testMap);

      // The keys get different hash codes between serialization and deserialization.
      UnstableHashKey.seed = 0xCAFE4711;

      @SuppressWarnings("unchecked")
      PersistentMap<UnstableHashKey, String> copy =
          (PersistentMap<UnstableHashKey, String>) deserialize(bytes);
      checked(copy);
      assertThat(copy.keySet()).containsExactlyElementsIn(keys);
      for (UnstableHashKey key : keys) {
        assertThat(copy.containsKey(key)).isTrue();
        assertThat(copy.get(key)).isEqualTo("value");
      }

      // The tree of the serialized map does not fit to the new hash codes,
      // so the tree of the copy cannot be the one that existed before serialization.
      assertThrows(IllegalStateException.class, () -> checked(testMap));
    } finally {
      UnstableHashKey.seed = 0;
    }
  }

  @Test
  public void testDeserializationOfDataWithOddLength() throws IOException, ClassNotFoundException {
    PersistentMap<String, String> testMap = createMap("a");
    byte[] bytes = serialize(testMap);
    assertThat(deserialize(bytes)).isEqualTo(testMap);

    // The serialized form contains an array with the key and the value. In the byte stream, the
    // length of the array (as int) is directly followed by the key (a marker byte for strings,
    // the length as short, and the characters). We reduce the length of the array to 1.
    byte[] lengthAndKey = {0, 0, 0, 2, ObjectStreamConstants.TC_STRING, 0, 1, 'a'};
    @Var int position = -1;
    for (int i = 0; i <= bytes.length - lengthAndKey.length; i++) {
      if (Arrays.equals(Arrays.copyOfRange(bytes, i, i + lengthAndKey.length), lengthAndKey)) {
        assertWithMessage("array is serialized only once").that(position).isEqualTo(-1);
        position = i;
      }
    }
    assertThat(position).isAtLeast(0);
    bytes[position + 3] = 1;

    assertThrows(InvalidObjectException.class, () -> deserialize(bytes));
  }

  @Test
  public void testDeserializationOfInvalidData() throws ReflectiveOperationException {
    // Invalid serialized data cannot be created with the public API,
    // so we manipulate the object that is serialized instead of the map.
    Class<?> proxyClass = Class.forName(PersistentChampMap.class.getName() + "$SerializationProxy");
    Constructor<?> constructor = proxyClass.getDeclaredConstructor(PersistentChampMap.class);
    constructor.setAccessible(true);
    Field entriesField = proxyClass.getDeclaredField("entries");
    entriesField.setAccessible(true);
    Method readResolve = proxyClass.getDeclaredMethod("readResolve");
    readResolve.setAccessible(true);

    Object validProxy = constructor.newInstance(createMap("a", "b"));
    assertThat(readResolve.invoke(validProxy)).isEqualTo(createMap("a", "b"));

    Object proxyWithNullKey = constructor.newInstance(createMap("a", "b"));
    ((Object[]) entriesField.get(proxyWithNullKey))[2] = null;
    InvocationTargetException nullKeyException =
        assertThrows(InvocationTargetException.class, () -> readResolve.invoke(proxyWithNullKey));
    assertThat(nullKeyException).hasCauseThat().isInstanceOf(InvalidObjectException.class);

    Object proxyWithDuplicateKey = constructor.newInstance(createMap("a", "b"));
    ((Object[]) entriesField.get(proxyWithDuplicateKey))[2] = "a";
    ((Object[]) entriesField.get(proxyWithDuplicateKey))[0] = "a";
    InvocationTargetException duplicateKeyException =
        assertThrows(
            InvocationTargetException.class, () -> readResolve.invoke(proxyWithDuplicateKey));
    assertThat(duplicateKeyException).hasCauseThat().isInstanceOf(InvalidObjectException.class);
  }

  @Test
  public void testDeserializationOfDataWithoutEntries() throws IOException, ClassNotFoundException {
    PersistentMap<String, String> testMap = createMap("a");
    byte[] bytes = serialize(testMap);
    assertThat(deserialize(bytes)).isEqualTo(testMap);

    // The serialized form ends with the array of entries, which follows directly after the end
    // of the description of its class (a marker for the end and a null reference as super class).
    // We replace the array by a null reference.
    byte[] startOfArray = {
      ObjectStreamConstants.TC_ENDBLOCKDATA,
      ObjectStreamConstants.TC_NULL,
      ObjectStreamConstants.TC_ARRAY,
      ObjectStreamConstants.TC_CLASSDESC,
    };
    @Var int position = -1;
    for (int i = 0; i <= bytes.length - startOfArray.length; i++) {
      if (Arrays.equals(Arrays.copyOfRange(bytes, i, i + startOfArray.length), startOfArray)) {
        assertWithMessage("array is serialized only once").that(position).isEqualTo(-1);
        position = i;
      }
    }
    assertThat(position).isAtLeast(0);
    byte[] bytesWithoutEntries = Arrays.copyOf(bytes, position + 3);
    bytesWithoutEntries[position + 2] = ObjectStreamConstants.TC_NULL;

    assertThrows(InvalidObjectException.class, () -> deserialize(bytesWithoutEntries));
  }

  @Test
  public void testDeserializationWithoutProxy() throws IOException {
    // Maps are never serialized directly, so we need to write the data for this ourselves:
    // an object of a class that is described by name, serialVersionUID, flags, and an empty list
    // of fields, and that has neither annotations nor a serializable super class nor field values.
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      out.writeShort(ObjectStreamConstants.STREAM_MAGIC);
      out.writeShort(ObjectStreamConstants.STREAM_VERSION);
      out.writeByte(ObjectStreamConstants.TC_OBJECT);
      out.writeByte(ObjectStreamConstants.TC_CLASSDESC);
      out.writeUTF(PersistentChampMap.class.getName());
      out.writeLong(ObjectStreamClass.lookup(PersistentChampMap.class).getSerialVersionUID());
      out.writeByte(ObjectStreamConstants.SC_SERIALIZABLE);
      out.writeShort(0);
      out.writeByte(ObjectStreamConstants.TC_ENDBLOCKDATA);
      out.writeByte(ObjectStreamConstants.TC_NULL);
    }

    InvalidObjectException expected =
        assertThrows(InvalidObjectException.class, () -> deserialize(bytes.toByteArray()));
    assertThat(expected).hasMessageThat().isEqualTo("Proxy required");
  }

  // conversion from and to PathCopyingPersistentTreeMap

  @Test
  public void testConversionToTreeMap() {
    for (HashProfile profile : HashProfile.values()) {
      map = PersistentChampMap.of();
      for (int i = 99; i >= 0; i--) {
        put(profile.key(i * 7 % 100), i % 10 == 0 ? null : "value" + i);
      }

      PersistentSortedMap<TestKey, @Nullable String> treeMap =
          PathCopyingPersistentTreeMap.copyOf(map);
      assertThat(treeMap).isInstanceOf(PathCopyingPersistentTreeMap.class);
      ((PathCopyingPersistentTreeMap<?, ?>) treeMap).checkAssertions();
      new EqualsTester().addEqualityGroup(map, treeMap).testEquals();
      assertThat(treeMap.keySet()).isInStrictOrder();
      assertThat(treeMap.keySet()).containsExactlyElementsIn(map.keySet());
      assertThat(treeMap.entrySet()).containsExactlyElementsIn(map.entrySet());
      assertThat(treeMap.firstKey()).isEqualTo(profile.key(0));
      assertThat(treeMap.lastKey()).isEqualTo(profile.key(99));

      // round trip
      PersistentMap<TestKey, @Nullable String> champMap = PersistentChampMap.copyOf(treeMap);
      new EqualsTester().addEqualityGroup(map, treeMap, champMap).testEquals();
      checked(champMap);
      assertThat(champMap.equals(map)).isTrue();
      assertThat(map.equals(champMap)).isTrue();
      assertThat(PathCopyingPersistentTreeMap.copyOf(champMap)).isEqualTo(treeMap);
    }
  }

  @Test
  public void testConversionOfEmptyMap() {
    assertThat(PathCopyingPersistentTreeMap.copyOf(PersistentChampMap.<String, String>of()))
        .isSameInstanceAs(PathCopyingPersistentTreeMap.of());
    assertThat(PersistentChampMap.copyOf(PathCopyingPersistentTreeMap.<String, String>of()))
        .isSameInstanceAs(PersistentChampMap.of());
  }

  // factory methods

  @Test
  public void testFactories() {
    assertThat(PersistentChampMap.of()).isSameInstanceAs(PersistentChampMap.of());
    assertThat(PersistentChampMap.of()).isInstanceOf(PersistentChampMap.class);

    PersistentMap<TestKey, String> testMap = createMap(key(1), key(2));
    assertThat(PersistentChampMap.copyOf(testMap)).isSameInstanceAs(testMap);

    ImmutableMap<TestKey, String> content = ImmutableMap.of(key(1), "value", key(2), "value");
    assertThat(checked(PersistentChampMap.copyOf(content))).isEqualTo(testMap);
    assertThat(PersistentChampMap.copyOf(ImmutableMap.of()))
        .isSameInstanceAs(PersistentChampMap.of());

    PersistentSortedMap<TestKey, String> treeMap = PathCopyingPersistentTreeMap.copyOf(content);
    assertThat(PersistentChampMap.copyOf(treeMap)).isNotSameInstanceAs(treeMap);
    assertThat(checked(PersistentChampMap.copyOf(treeMap))).isEqualTo(testMap);
    // The sorted map has its own factory methods with its own empty map.
    assertThat(PathCopyingPersistentTreeMap.copyOf(treeMap)).isSameInstanceAs(treeMap);
    PersistentSortedMap<TestKey, String> emptyTreeMap = PathCopyingPersistentTreeMap.of();
    assertThat(emptyTreeMap).isNotSameInstanceAs(PersistentChampMap.of());
  }

  @Test
  public void testCopyOfMapWithMoreSpecificTypes() {
    ImmutableMap<String, Integer> content = ImmutableMap.of("a", 1, "b", 2);
    PersistentMap<Object, Number> copy = PersistentChampMap.copyOf(content);
    assertThat(checked(copy)).isEqualTo(content);
    PersistentMap<Object, Number> extendedCopy = copy.putAndCopy(3, 3.5);
    assertThat(checked(extendedCopy)).containsExactly("a", 1, "b", 2, 3, 3.5);

    // A map of this class is returned as it is, also with more general types.
    PersistentMap<String, Integer> champMap = PersistentChampMap.copyOf(content);
    PersistentMap<Object, Number> sameMap = PersistentChampMap.copyOf(champMap);
    assertThat(sameMap).isSameInstanceAs(champMap);
    // The original map is not affected by what is done with the result.
    assertThat(checked(sameMap.putAndCopy(3, 3.5))).hasSize(3);
    assertThat(champMap).isEqualTo(content);

    PersistentSortedMap<String, Integer> treeMap = PathCopyingPersistentTreeMap.copyOf(content);
    PersistentMap<Comparable<?>, Object> copyOfTreeMap = PersistentChampMap.copyOf(treeMap);
    assertThat(checked(copyOfTreeMap)).isEqualTo(content);
  }

  @Test
  public void testCollector() {
    for (HashProfile profile : HashProfile.values()) {
      Map<TestKey, String> expected =
          IntStream.range(0, 100).boxed().collect(Collectors.toMap(profile::key, i -> "value" + i));

      assertThat(
              checked(
                  IntStream.range(0, 100)
                      .boxed()
                      .collect(
                          PersistentChampMap.toPersistentChampMap(profile::key, i -> "value" + i))))
          .isEqualTo(expected);
    }

    assertThat(Stream.<String>of().collect(PersistentChampMap.toPersistentChampMap(s -> s, s -> s)))
        .isSameInstanceAs(PersistentChampMap.of());
  }

  @Test
  public void testCollectorWithInvalidElements() {
    IllegalArgumentException duplicateKeyException =
        assertThrows(
            IllegalArgumentException.class,
            () ->
                Stream.of("a", "bb", "c", "dd", "e")
                    .collect(PersistentChampMap.toPersistentChampMap(String::length, s -> s)));
    assertThat(duplicateKeyException).hasMessageThat().isEqualTo("Duplicate key 1");

    // also with identical values
    assertThrows(
        IllegalArgumentException.class,
        () -> Stream.of("a", "a").collect(PersistentChampMap.toPersistentChampMap(s -> s, s -> s)));

    assertThrows(
        NullPointerException.class,
        () ->
            Stream.of("a", "b")
                .collect(PersistentChampMap.toPersistentChampMap(s -> s, s -> null)));
    assertThrows(
        NullPointerException.class,
        () ->
            Stream.of("a", "b")
                .collect(PersistentChampMap.toPersistentChampMap(s -> null, s -> s)));
    assertThrows(
        NullPointerException.class,
        () ->
            Stream.of("a", "b")
                .collect(
                    PersistentChampMap.toPersistentChampMap(s -> s, s -> null, (v1, v2) -> v1)));
    assertThrows(
        NullPointerException.class,
        () ->
            Stream.of("a", "b")
                .collect(
                    PersistentChampMap.toPersistentChampMap(s -> null, s -> s, (v1, v2) -> v1)));

    assertThrows(
        NullPointerException.class, () -> PersistentChampMap.toPersistentChampMap(null, s -> s));
    assertThrows(
        NullPointerException.class, () -> PersistentChampMap.toPersistentChampMap(s -> s, null));
    assertThrows(
        NullPointerException.class,
        () -> PersistentChampMap.toPersistentChampMap(s -> s, s -> s, null));
  }

  @Test
  public void testCollectorWithMergeFunction() {
    for (HashProfile profile : HashProfile.values()) {
      // The merge function is not commutative, so this checks the order of the merging.
      Map<TestKey, String> expected =
          IntStream.range(0, 1000)
              .boxed()
              .collect(
                  Collectors.toMap(i -> profile.key(i % 50), i -> "," + i, (v1, v2) -> v1 + v2));

      assertThat(
              checked(
                  IntStream.range(0, 1000)
                      .boxed()
                      .collect(
                          PersistentChampMap.toPersistentChampMap(
                              i -> profile.key(i % 50), i -> "," + i, (v1, v2) -> v1 + v2))))
          .isEqualTo(expected);
    }
  }

  @Test
  public void testCollectorWithMergeFunctionNeedsOnlyOneHashCodePerElement() {
    // 20 keys without common prefix, each of them three times as different object
    List<TestKey> keys = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      keys.add(key(i % 20));
    }

    // a merge function that returns a new value, the present value, or null (removing the key)
    Map<TestKey, String> expected =
        keys.stream()
            .collect(
                Collectors.toMap(
                    key -> key,
                    key -> "value" + key.id,
                    (v1, v2) -> v1.endsWith("0") ? null : v1.endsWith("1") ? v1 : v1 + v2));
    keys.forEach(key -> key.hashCodeCalls = 0);

    PersistentMap<TestKey, String> result =
        keys.stream()
            .collect(
                PersistentChampMap.toPersistentChampMap(
                    key -> key,
                    key -> "value" + key.id,
                    (v1, v2) -> v1.endsWith("0") ? null : v1.endsWith("1") ? v1 : v1 + v2));

    // This needs to be checked first, because the other checks call hashCode() as well.
    for (TestKey key : keys) {
      assertWithMessage("hashCode() calls for %s", key).that(key.hashCodeCalls).isEqualTo(1);
    }
    assertThat(checked(result)).isEqualTo(expected);
  }

  @Test
  public void testCollectorWithMergeFunctionReturningNull() {
    for (HashProfile profile : HashProfile.values()) {
      // Like for Collectors.toMap(), a key is removed if the merge function returns null,
      // and may be added again later on. Here keys remain if they appear 1 or 3 times.
      Map<TestKey, String> expected =
          Stream.of(0, 1, 2, 3, 4, 1, 3, 3, 5, 5)
              .collect(Collectors.toMap(profile::key, i -> "value", (v1, v2) -> null));
      assertThat(expected).hasSize(4);

      assertThat(
              checked(
                  Stream.of(0, 1, 2, 3, 4, 1, 3, 3, 5, 5)
                      .collect(
                          PersistentChampMap.toPersistentChampMap(
                              profile::key, i -> "value", (v1, v2) -> null))))
          .isEqualTo(expected);
    }
  }

  @Test
  public void testCollectorWithParallelStream() {
    for (HashProfile profile : HashProfile.values()) {
      Map<TestKey, String> expected =
          IntStream.range(0, 3000)
              .boxed()
              .collect(Collectors.toMap(profile::key, i -> "value" + i));
      assertThat(
              checked(
                  IntStream.range(0, 3000)
                      .boxed()
                      .parallel()
                      .collect(
                          PersistentChampMap.toPersistentChampMap(profile::key, i -> "value" + i))))
          .isEqualTo(expected);

      Map<TestKey, String> expectedMerged =
          IntStream.range(0, 3000)
              .boxed()
              .collect(
                  Collectors.toMap(i -> profile.key(i % 100), i -> "," + i, (v1, v2) -> v1 + v2));
      assertThat(
              checked(
                  IntStream.range(0, 3000)
                      .boxed()
                      .parallel()
                      .collect(
                          PersistentChampMap.toPersistentChampMap(
                              i -> profile.key(i % 100), i -> "," + i, (v1, v2) -> v1 + v2))))
          .isEqualTo(expectedMerged);

      assertThrows(
          IllegalArgumentException.class,
          () ->
              IntStream.range(0, 3000)
                  .boxed()
                  .parallel()
                  .collect(
                      PersistentChampMap.toPersistentChampMap(
                          i -> profile.key(i % 2999), i -> "")));
    }
  }
}

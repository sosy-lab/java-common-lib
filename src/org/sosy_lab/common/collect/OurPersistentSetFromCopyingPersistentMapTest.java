// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2026 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common.collect;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.testing.SetTestSuiteBuilder;
import com.google.common.collect.testing.TestStringSetGenerator;
import com.google.common.collect.testing.features.CollectionFeature;
import com.google.common.collect.testing.features.CollectionSize;
import com.google.errorprone.annotations.DoNotCall;
import com.google.errorprone.annotations.Immutable;
import java.io.Serializable;
import java.util.AbstractMap;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import junit.framework.JUnit4TestAdapter;
import junit.framework.Test;
import junit.framework.TestSuite;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Runs the general tests for {@link OurPersistentSetFromPersistentMap} with a backing map that
 * behaves differently from {@link PathCopyingPersistentTreeMap}: it is unsorted and supports <code>
 * null</code> and arbitrary objects as keys.
 */
public class OurPersistentSetFromCopyingPersistentMapTest
    extends PersistentSetTest.GeneralPersistentSetTests {

  /**
   * Trivial implementation of {@link PersistentMap} for tests that copies a {@link HashMap} for
   * every change. Like other implementations it does not guarantee to return the same instance if
   * {@link #removeAndCopy(Object)} or {@link #empty()} do not change anything, and {@link
   * #putAndCopy(Object, Object)} returns the same instance only if the key is already present with
   * the identical value (like {@link PathCopyingPersistentTreeMap}, it does not use {@link
   * Object#equals(Object)} for the values).
   */
  @Immutable(containerOf = {"K", "V"})
  private static final class CopyingPersistentMap<K, V extends @Nullable Object>
      extends AbstractMap<K, V> implements PersistentMap<K, V>, Serializable {

    private static final long serialVersionUID = -6195403374610223414L;

    // This is always a HashMap, which is serializable,
    // and it is never modified after the instance was returned by a method.
    @SuppressWarnings({"Immutable", "serial"})
    private final Map<K, V> map;

    private CopyingPersistentMap(Map<K, V> pMap) {
      map = new HashMap<>(pMap);
    }

    static <K, V extends @Nullable Object> PersistentMap<K, V> of() {
      return new CopyingPersistentMap<>(ImmutableMap.of());
    }

    @Override
    public Set<Entry<K, V>> entrySet() {
      return Collections.unmodifiableMap(map).entrySet();
    }

    @Override
    public PersistentMap<K, V> putAndCopy(K pKey, V pValue) {
      if (map.containsKey(pKey) && map.get(pKey) == pValue) {
        return this;
      }
      CopyingPersistentMap<K, V> result = new CopyingPersistentMap<>(map);
      result.map.put(pKey, pValue);
      return result;
    }

    @Override
    public PersistentMap<K, V> removeAndCopy(Object pKey) {
      CopyingPersistentMap<K, V> result = new CopyingPersistentMap<>(map);
      result.map.remove(pKey);
      return result;
    }

    @Override
    public PersistentMap<K, V> empty() {
      return of();
    }

    // PersistentMap requires an explicit implementation of all modifying methods.

    @Deprecated
    @Override
    @DoNotCall
    public void clear() {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public V put(K key, V value) {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public V putIfAbsent(K pKey, V pValue) {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public void putAll(Map<? extends K, ? extends V> pM) {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public V remove(Object pKey) {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public boolean remove(Object pKey, Object pValue) {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public V replace(K pKey, V pValue) {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public boolean replace(K pKey, V pOldValue, V pNewValue) {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public V compute(K pKey, BiFunction<? super K, ? super V, ? extends V> pRemappingFunction) {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public V computeIfAbsent(K pKey, Function<? super K, ? extends V> pMappingFunction) {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public V computeIfPresent(
        K pKey, BiFunction<? super K, ? super V, ? extends V> pRemappingFunction) {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public V merge(
        K pKey, V pValue, BiFunction<? super V, ? super V, ? extends V> pRemappingFunction) {
      throw new UnsupportedOperationException();
    }

    @Deprecated
    @Override
    @DoNotCall
    public void replaceAll(BiFunction<? super K, ? super V, ? extends V> pFunction) {
      throw new UnsupportedOperationException();
    }
  }

  private static class PersistentSetGenerator extends TestStringSetGenerator {

    @Override
    protected Set<String> create(String[] pElements) {
      return createEmptySetFromCopyingMap().addAllAndCopy(Arrays.asList(pElements));
    }
  }

  public static Test suite() {
    TestSuite suite = new TestSuite();
    suite.addTest(new JUnit4TestAdapter(OurPersistentSetFromCopyingPersistentMapTest.class));

    suite.addTest(
        SetTestSuiteBuilder.using(new PersistentSetGenerator())
            .named("OurPersistentSetFromPersistentMap with CopyingPersistentMap")
            .withFeatures(
                CollectionFeature.ALLOWS_NULL_VALUES,
                CollectionFeature.SERIALIZABLE,
                CollectionSize.ANY)
            .createTestSuite());

    return suite;
  }

  private static PersistentSet<String> createEmptySetFromCopyingMap() {
    return PersistentSet.newSetFromMap(CopyingPersistentMap.<String, Boolean>of());
  }

  @Override
  PersistentSet<String> createEmptySet() {
    return createEmptySetFromCopyingMap();
  }
}

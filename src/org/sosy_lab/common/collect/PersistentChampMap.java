// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2026 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common.collect;

import static com.google.common.base.Preconditions.checkNotNull;
import static com.google.common.base.Preconditions.checkState;

import com.google.common.annotations.VisibleForTesting;
import com.google.common.collect.Maps;
import com.google.common.collect.UnmodifiableIterator;
import com.google.errorprone.annotations.CanIgnoreReturnValue;
import com.google.errorprone.annotations.Immutable;
import com.google.errorprone.annotations.Var;
import com.google.errorprone.annotations.concurrent.LazyInit;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.InvalidObjectException;
import java.io.ObjectInputStream;
import java.io.Serializable;
import java.util.AbstractCollection;
import java.util.AbstractSet;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collector;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * This is an implementation of {@link PersistentMap} that is based on hashing. The data structure
 * is a CHAMP (compressed hash-array mapped prefix-tree) with path copying, as described by Michael
 * J. Steindorfer and Jurgen J. Vinju in "Optimizing Hash-Array Mapped Tries for Fast and Lean
 * Immutable JVM Collections" (OOPSLA 2015): a tree whose nodes have up to 32 branches, where the
 * branch taken on each level is selected by 5 bits of the hash code of the key.
 *
 * <p>The operations insert, lookup, and remove visit at most 7 nodes (plus a list of all keys with
 * the same hash code as the given key), so they run in effectively constant time as long as the
 * hash codes of the keys are well distributed. Keys with identical hash codes are stored in a list
 * that is searched linearly, so many such keys degrade these operations to linear time. Insert and
 * remove copy only the nodes on the path to the changed entry. The map needs no object per entry.
 * If sorted iteration or guaranteed logarithmic time is needed, use {@link
 * PathCopyingPersistentTreeMap} instead.
 *
 * <p>The keys need to have implementations of {@link Object#hashCode()} and {@link
 * Object#equals(Object)} that are consistent with each other and do not change while the key is in
 * a map. The values must not change their {@link Object#hashCode()} and {@link
 * Object#equals(Object)} while they are in a map either, because the map remembers its own hash
 * code once it was computed, and this hash code depends on the hash codes of the values.
 *
 * <p>This implementation does not support <code>null</code> keys, but <code>null</code> values. All
 * supported methods throw {@link NullPointerException} if a <code>null</code> key or another <code>
 * null</code> argument is passed. The only exceptions are the parameters that stand for a value (in
 * {@link #putAndCopy(Object, Object)}, {@link #containsValue(Object)}, and {@link
 * #getOrDefault(Object, Object)}) and the parameter of {@link #equals(Object)}. (The modifying
 * methods inherited from {@link Map} are not supported and throw {@link
 * UnsupportedOperationException} for all arguments.)
 *
 * <p>The iteration order is unspecified but deterministic: The same sequence of operations on keys
 * with reproducible hash codes always yields the same iteration order. The order depends on the
 * hash codes of the keys, and for keys with identical hash codes additionally on the order of the
 * insertions and removals. Consequently, two equal maps can have different iteration orders if they
 * contain keys with identical hash codes and were created differently. For the same reason, a
 * collector of this class can produce another iteration order for a parallel stream than for a
 * sequential stream if keys have identical hash codes and the merge function returns <code>null
 * </code> for some of them (which removes a key, such that a later element adds it again at another
 * position). Note that for keys that do not override {@link Object#hashCode()} and for enums, the
 * JVM does not guarantee the same hash codes in every run, so the iteration order of maps with such
 * keys is not guaranteed to be reproducible across runs of the program.
 *
 * <p>{@link #equals(Object)} skips all parts that two instances of this class share. Furthermore,
 * each map knows the hash code of its key set, so comparing two instances of this class takes
 * constant time if these hash codes differ (which is the case for most, but not all, pairs of maps
 * with different key sets). {@link #hashCode()} is linear in the size of the map on the first call
 * and constant afterwards. The hash code of the whole map is deliberately not kept up to date on
 * every modification: this would require calling {@link Object#hashCode()} for each inserted value,
 * and if a value is for example a large collection that does not cache its hash code, each
 * insertion would take linear time in the size of that value.
 *
 * <p>As for all {@link PersistentMap}s, all collection views and all iterators are immutable. They
 * always show the content of the map instance from which they were created, and every attempt to
 * change this content through them throws {@link UnsupportedOperationException}. (A modifying
 * operation that has nothing to change, for example removing an element that is not present, may
 * return normally instead.)
 *
 * <p>Instances are serializable if all keys and values are, with one restriction: an object graph
 * in which a key or value refers back to the map that contains it (a cycle through the map) is not
 * restored correctly if the map is serialized before the object that refers back to it:
 * deserialization then fails with an exception (for example a {@link ClassCastException}) or leaves
 * that reference pointing to an internal proxy object. The reason is that the map is created only
 * after all its keys and values have been read. If the object that refers back to the map is
 * serialized first, the reference to the map is restored correctly, but the map is created while
 * this object is still incomplete. If this object is a key of the map (or something that {@link
 * Object#hashCode()} or {@link Object#equals(Object)} of a key depend on), the key is then stored
 * under a wrong hash code and cannot be found afterwards, as it is the case for {@link
 * java.util.HashMap}.
 *
 * <p>All instances of this class are fully-thread safe. However, note that each modifying operation
 * allocates a new instance whose reference needs to be published safely in order to be usable by
 * other threads. Two concurrent accesses to a modifying operation on the same instance will create
 * two new maps, each reflecting exactly the operation executed by the current thread, and not
 * reflecting the operation executed by the other thread.
 *
 * @param <K> The type of keys.
 * @param <V> The type of values.
 */
@Immutable(containerOf = {"K", "V"})
@SuppressFBWarnings(value = "SING_SINGLETON_IMPLEMENTS_SERIALIZABLE", justification = "false alarm")
public final class PersistentChampMap<K, V extends @Nullable Object>
    extends AbstractImmutableMap<K, V> implements PersistentMap<K, V>, Serializable {

  private static final long serialVersionUID = -2748131837913296817L;

  // The hash code of a key is consumed in groups of 5 bits, starting with the least significant
  // bits: The node on the level with a given shift uses the bits (hash >>> shift) & LEVEL_MASK for
  // selecting one of its 32 branches. The shifts are 0, 5, ..., 30, so there are 7 levels of such
  // nodes, and on the last level only 2 bits are left (i.e., at most 4 branches are used).
  //
  // The hash codes are used as they are, without spreading their bits by an additional mixing
  // function. Mixing would cost time on every operation and cannot remove collisions of full hash
  // codes. It would only help for hash codes that differ solely in bits that are used late,
  // and because all 32 bits are used eventually (starting with the low bits, which differ for
  // typical hash codes such as those of small integers and strings), such keys only make the tree
  // deeper, but are never treated as collisions.
  private static final int BITS_PER_LEVEL = 5;
  private static final int LEVEL_MASK = (1 << BITS_PER_LEVEL) - 1;
  private static final int HASH_BITS = Integer.SIZE;
  private static final int BITMAP_LEVELS = (HASH_BITS + BITS_PER_LEVEL - 1) / BITS_PER_LEVEL;

  /**
   * A node of the tree. There are two kinds of nodes, and both are represented by this class:
   *
   * <p>A bitmap node has up to 32 branches, and each branch is either unused, or holds exactly one
   * entry of the map, or holds a sub-node with at least two entries. The two bitmaps tell which
   * branches hold an entry ({@link #dataMap}) or a sub-node ({@link #nodeMap}), and the array
   * {@link #content} stores only the used branches: first all entries, each as a key followed by
   * its value, in ascending order of their branches, and then all sub-nodes in descending order of
   * their branches. Putting entries at the front and sub-nodes at the back allows to compute the
   * position of both from the bitmaps without storing an offset (cf. {@link #keyIndex(int)} and
   * {@link #subNodeIndex(int)}), and iteration over the entries of a node does not need to skip
   * over sub-nodes.
   *
   * <p>A collision node holds two or more entries whose keys have exactly the same hash code. Both
   * bitmaps are 0, and the array stores the entries, each as a key followed by its value, in the
   * order in which they were inserted. Collision nodes are searched linearly.
   *
   * <p>Which kind a node is depends only on its depth in the tree and is never stored in the node
   * or determined by checking its type: The 7 levels that are selected by hash bits (shift &lt; 32)
   * consist of bitmap nodes, and all nodes on the level below (shift &gt;= 32) are collision nodes,
   * because two different keys end up in the same branch on all 7 levels only if their hash codes
   * are equal. This means that we need only one node class, such that all calls and field accesses
   * are monomorphic, and the code that descends in the tree knows the kind of node from the shift
   * that it needs to track anyway. The price is that two keys with identical hash code are always
   * stored below a chain of 7 bitmap nodes.
   *
   * <p>The nodes are not generic, because a node stores keys, values, and sub-nodes in the same
   * array anyway. Type safety is established by the methods of the map that return keys and values.
   */
  @Immutable
  private static final class Node {

    /** Bit i is set iff branch i holds an entry. Always disjoint from {@link #nodeMap}. */
    private final int dataMap;

    /** Bit i is set iff branch i holds a sub-node. Always disjoint from {@link #dataMap}. */
    private final int nodeMap;

    @SuppressWarnings("Immutable") // arrays are never modified after the node was created
    private final @Nullable Object[] content;

    Node(int pDataMap, int pNodeMap, @Nullable Object[] pContent) {
      dataMap = pDataMap;
      nodeMap = pNodeMap;
      content = pContent;
    }

    /**
     * Return the index of the first slot of {@link #content} that is not used by an entry. All
     * slots from this index on hold sub-nodes. This is valid for both kinds of nodes.
     */
    int payloadEnd() {
      return content.length - Integer.bitCount(nodeMap);
    }

    /**
     * Return the index of the key of the entry in the branch with the given bit. The value is
     * stored at the next index. The index is twice the number of entries in lower branches.
     */
    int keyIndex(int bit) {
      return 2 * Integer.bitCount(dataMap & (bit - 1));
    }

    /**
     * Return the index of the sub-node in the branch with the given bit. Sub-nodes are stored from
     * the end of the array, so we count the number of sub-nodes in lower branches from the end.
     */
    int subNodeIndex(int bit) {
      return content.length - 1 - Integer.bitCount(nodeMap & (bit - 1));
    }

    Node subNode(int index) {
      return (Node) content[index];
    }

    /**
     * Whether this node consists of exactly one entry. Such a node is never part of a tree, except
     * as root, cf. {@link PersistentChampMap#removeAndCopy0(Node, int, int, Object)}.
     */
    boolean isSingleEntry() {
      return nodeMap == 0 && content.length == 2;
    }
  }

  /** The bit in the bitmaps of the branch that a hash code selects on the level with a shift. */
  private static int bitFor(int hash, int shift) {
    return 1 << ((hash >>> shift) & LEVEL_MASK);
  }

  /**
   * Check whether a key that is given by the caller matches a key in the map. Like JDK maps, we
   * call equals() on the given key. The identity check is a cheap shortcut for the common case that
   * the same key object is used again.
   *
   * <p>Note that the stored key is not necessarily a key with the same hash code: we do not store
   * hash codes, so the entry that is found in the branch of a key is only known to agree with it in
   * the bits of the hash code that were used on the way to this entry. Thus equals() is also called
   * for such keys, at most once per lookup or update. (Only in collision nodes there are several
   * calls, but all keys there have the same hash code anyway.)
   */
  private static boolean keyEquals(Object key, @Nullable Object storedKey) {
    return key == storedKey || key.equals(storedKey);
  }

  // static creation methods

  // The empty map has an empty root node instead of no root node,
  // such that no method needs a special case for the empty map.
  private static final Node EMPTY_NODE = new Node(0, 0, new Object[0]);

  private static final PersistentChampMap<?, ?> EMPTY_MAP =
      new PersistentChampMap<>(EMPTY_NODE, 0, 0);

  /** Return an empty map. */
  @SuppressWarnings("unchecked")
  public static <K, V extends @Nullable Object> PersistentMap<K, V> of() {
    return (PersistentMap<K, V>) EMPTY_MAP;
  }

  /**
   * Return a map with the same entries as the given map. If the given map is a {@link
   * PersistentChampMap}, it is returned itself, all other maps (including {@link
   * PathCopyingPersistentTreeMap}) are copied. For the other direction, use {@link
   * PathCopyingPersistentTreeMap#copyOf(Map)}.
   *
   * @throws NullPointerException If the given map contains a <code>null</code> key.
   */
  public static <K, V extends @Nullable Object> PersistentMap<K, V> copyOf(
      Map<? extends K, ? extends V> map) {
    checkNotNull(map);

    if (map instanceof PersistentChampMap<?, ?>) {
      // Treating a map with more specific types as PersistentMap<K, V> is safe because the map is
      // immutable: Every key and value that can be read from it is a K or V, and nothing can be
      // written into it, as putAndCopy() creates a new map and leaves this one unchanged.
      @SuppressWarnings("unchecked")
      PersistentMap<K, V> result = (PersistentChampMap<K, V>) map;
      return result;
    }

    Accumulator<K, V> result = new Accumulator<>(null);
    for (Map.Entry<? extends K, ? extends V> entry : map.entrySet()) {
      result.put(checkNotNull(entry.getKey()), entry.getValue());
    }
    return result.build();
  }

  /**
   * Return a {@link Collector} that accumulates elements into a {@link PersistentChampMap}. Keys
   * and values are the result of the respective functions. If duplicate keys appear, the collector
   * throws an {@link IllegalArgumentException}. If a key or a value is <code>null</code>, the
   * collector throws a {@link NullPointerException}.
   */
  public static <T, K, V extends @Nullable Object>
      Collector<T, ?, PersistentMap<K, V>> toPersistentChampMap(
          Function<? super T, ? extends K> keyFunction,
          Function<? super T, ? extends V> valueFunction) {
    return createCollector(keyFunction, valueFunction, null);
  }

  /**
   * Return a {@link Collector} that accumulates elements into a {@link PersistentChampMap}. Keys
   * and values are the result of the respective functions. Duplicate keys are resolved using the
   * given merge function, which is called with the value that is already present and the new value,
   * in encounter order of the elements. As for {@link java.util.stream.Collectors#toMap(Function,
   * Function, BinaryOperator)}, a key is removed if the merge function returns <code>null</code>.
   * If a key or a value is <code>null</code>, the collector throws a {@link NullPointerException}.
   */
  public static <T, K, V extends @Nullable Object>
      Collector<T, ?, PersistentMap<K, V>> toPersistentChampMap(
          Function<? super T, ? extends K> keyFunction,
          Function<? super T, ? extends V> valueFunction,
          BinaryOperator<V> mergeFunction) {
    return createCollector(keyFunction, valueFunction, checkNotNull(mergeFunction));
  }

  private static <T, K, V extends @Nullable Object>
      Collector<T, ?, PersistentMap<K, V>> createCollector(
          Function<? super T, ? extends K> keyFunction,
          Function<? super T, ? extends V> valueFunction,
          @Nullable BinaryOperator<V> mergeFunction) {
    checkNotNull(keyFunction);
    checkNotNull(valueFunction);
    // We do not collect into a java.util.Map first, because inserting directly needs less work
    // and lets us call the merge function in encounter order with the expected arguments.
    return Collector.<T, Accumulator<K, V>, PersistentMap<K, V>>of(
        () -> new Accumulator<>(mergeFunction),
        (accumulator, element) ->
            accumulator.merge(
                checkNotNull(keyFunction.apply(element)),
                checkNotNull(valueFunction.apply(element))),
        Accumulator::mergeAll,
        Accumulator::build);
  }

  // TODO Add an internal transient builder for bulk construction (copyOf, collectors,
  // deserialization). Currently these insert entry by entry with path copying using this class.
  //
  // Idea (known as "transient" collections; the artifact of the paper by Steindorfer and Vinju,
  // OOPSLA 2015, contains such builders): during construction, nodes that were created by the
  // builder itself are updated in place instead of being copied. Each node records an owner token;
  // a node may be mutated only by the builder holding the same token, and the token is dropped when
  // the finished map is handed out, which freezes all nodes at once.
  //
  // Benefits:
  // - Building a map of n entries (without many keys of identical hash code, whose collision node
  //   is copied on every insertion in both cases) allocates O(n) instead of O(n log n) memory: a
  //   node object is created only once per builder and updated in place afterwards, instead of
  //   being created anew by every insertion that passes through it. (Only its array is replaced
  //   by a larger one when the node grows, unless arrays get spare capacity, cf. the drawbacks.)
  // - No intermediate versions of the root path become garbage for every single insertion.
  //
  // Drawbacks:
  // - Every node needs an additional reference field for the owner token, in all maps, not only
  //   while building (currently a node has two int fields and one array reference).
  // - Nodes are no longer deeply immutable: the final fields dataMap, nodeMap, and content would
  //   have to become mutable, and thread-safety of published maps then depends on the builder
  //   never touching a node after publication.
  // - The array of a node still has to be replaced whenever the node grows, or arrays need spare
  //   capacity, which costs memory in the finished map or requires trimming all arrays at the end.
  // - putAndCopy0, mergeTwoEntries, and the array-copying helpers (withValue, withSubNode,
  //   withEntryReplacedBySubNode, and the insertions in putAndCopy0 itself) need in-place variants
  //   that must produce the same canonical form (cf. checkAssertions) as the copying variants.
  //   Removal is only needed for a merge function that returns null and could keep copying.
  // - The order of entries in collision nodes, and thus the iteration order, must stay the same
  //   as for entry-by-entry insertion.
  //
  // Affected code if this is implemented or if the data structure changes: Node (fields),
  // putAndCopy0, mergeTwoEntries, the array-copying helpers, this class and its users (copyOf,
  // createCollector, SerializationProxy), and checkAssertions (which would have to check that no
  // reachable node has an owner).

  /**
   * Mutable helper for creating a map from many entries. It inserts the entries one by one into a
   * tree (with path copying), but does not create a map instance for each intermediate result.
   */
  private static final class Accumulator<K, V extends @Nullable Object> {

    private final @Nullable BinaryOperator<V> mergeFunction;

    private Node root = EMPTY_NODE;
    private int size = 0;
    private int keySetHash = 0;

    private final PutResult putResult = new PutResult();

    /**
     * Create an instance.
     *
     * @param pMergeFunction The function for resolving duplicate keys in {@link #merge(Object,
     *     Object)}, or null if duplicate keys should be rejected.
     */
    Accumulator(@Nullable BinaryOperator<V> pMergeFunction) {
      mergeFunction = pMergeFunction;
    }

    /**
     * Add an entry, replacing the value if the key is already present.
     *
     * @return Whether the key was added (otherwise only its value was replaced).
     */
    @CanIgnoreReturnValue
    boolean put(K key, V value) {
      return put(key, key.hashCode(), value);
    }

    @CanIgnoreReturnValue
    private boolean put(K key, int hash, V value) {
      putResult.keyWasPresent = false;
      root = putAndCopy0(root, 0, hash, key, value, putResult);
      if (putResult.keyWasPresent) {
        return false;
      }
      size++;
      keySetHash += hash;
      return true;
    }

    /**
     * Add an entry. If the key is already present, the merge function decides about the value, or
     * the entry is rejected if there is no merge function.
     */
    void merge(K key, V value) {
      int hash = key.hashCode();

      if (mergeFunction == null) {
        // Without merge function we can insert right away and need no lookup before: If the key
        // turns out to be present, the collection fails and the changed tree is never used.
        if (!put(key, hash, value)) {
          throw new IllegalArgumentException("Duplicate key " + key);
        }
        return;
      }

      // With merge function, the value to insert depends on the present value, so we look it up
      // first (which allocates nothing) and then change the tree exactly once. Inserting first
      // and correcting the value afterwards would copy the path to the entry twice for every
      // duplicate key, and streams that are collected with a merge function can consist mostly
      // of duplicate keys (for example when grouping or counting).
      Node absent = root; // a marker object that is never a value, like in containsKey()
      Object oldValue = find(root, key, hash, absent);
      if (oldValue == absent) {
        put(key, hash, value);
        return;
      }
      @SuppressWarnings("unchecked")
      V mergedValue = mergeFunction.apply((V) oldValue, value);
      if (mergedValue == null) {
        root = removeAndCopy0(root, 0, hash, key);
        size--;
        keySetHash -= hash;
      } else {
        // This copies nothing if the merge function returned the value that is already present.
        put(key, hash, mergedValue);
      }
    }

    /** Add all entries of another instance (used for parallel streams). */
    @CanIgnoreReturnValue
    Accumulator<K, V> mergeAll(Accumulator<K, V> other) {
      @SuppressWarnings("unchecked")
      BiConsumer<Object, Object> merge = (key, value) -> merge((K) key, (V) value);
      forEach0(other.root, merge);
      return this;
    }

    PersistentMap<K, V> build() {
      return size == 0
          ? PersistentChampMap.<K, V>of()
          : new PersistentChampMap<>(root, size, keySetHash);
    }
  }

  // state and constructor

  // The fields are transient because this class is serialized via SerializationProxy.

  private final transient Node root;

  // In contrast to the tree map, the size is always stored: we need to keep track of whether an
  // update added a key anyway for keySetHash, and equals() benefits from a known size.
  private final transient int size;

  // The sum of the hash codes of all keys, i.e., keySet().hashCode().
  // It is kept up to date on each insertion and removal, which is practically free
  // because these operations need the hash code of the affected key anyway.
  // Its purpose is to let equals() return immediately for two maps whose key sets have different
  // hash codes. (Different key sets with the same hash code are still compared entry by entry.)
  private final transient int keySetHash;

  // The hash code of this map as defined by Map.hashCode(), or 0 if it is not yet computed or
  // really is 0. The latter case is not rare (it holds for example for every map in which each key
  // has the same hash code as its value, like a map from objects to themselves), so we remember it
  // in hashCodeIsZero in order to not compute the hash code again on every call.
  // This is computed lazily instead of being kept up to date like keySetHash, because the latter
  // would call hashCode() on every inserted value, and this can be arbitrarily expensive, for
  // example for a value that is itself a large collection that does not cache its hash code.
  //
  // Both fields are written without synchronization. This is safe: for each map, at most one of
  // the two fields is ever written, and always with the same value, so there is only a single
  // write that other threads can miss, and no combination of the two fields that could be seen
  // half-written. A thread that does not see the write yet merely computes the same result again.
  @LazyInit private transient int hashCode;
  @LazyInit private transient boolean hashCodeIsZero;

  // Collection views are not cached, in order to keep the map objects small: Maps are typically
  // created in large numbers by putAndCopy(), whereas the view objects are small and short-lived.

  private PersistentChampMap(Node pRoot, int pSize, int pKeySetHash) {
    root = pRoot;
    size = pSize;
    keySetHash = pKeySetHash;
  }

  // private utility methods

  /**
   * Find the value for a key.
   *
   * @param node The root of the tree to search in.
   * @param key The key to search for.
   * @param hash The hash code of the key.
   * @param absent An arbitrary object that is returned if the key is not present. Passing an object
   *     that cannot be a value allows to distinguish a missing key from a null value.
   * @return The value for the key (may be null) or {@code absent}.
   */
  private static @Nullable Object find(
      @Var Node node, Object key, int hash, @Nullable Object absent) {
    for (int shift = 0; shift < HASH_BITS; shift += BITS_PER_LEVEL) {
      int bit = bitFor(hash, shift);
      if ((node.dataMap & bit) != 0) {
        int index = node.keyIndex(bit);
        return keyEquals(key, node.content[index]) ? node.content[index + 1] : absent;
      }
      if ((node.nodeMap & bit) == 0) {
        return absent;
      }
      node = node.subNode(node.subNodeIndex(bit));
    }

    // All hash bits were used, so we have reached a collision node.
    Object[] content = node.content;
    for (int i = 0; i < content.length; i += 2) {
      if (keyEquals(key, content[i])) {
        return content[i + 1];
      }
    }
    return absent;
  }

  private static void checkAssertions(Node node, int shift, int prefix, int[] sizeAndKeySetHash) {
    Object[] content = node.content;

    if (shift >= HASH_BITS) {
      // collision node
      checkState(node.dataMap == 0 && node.nodeMap == 0, "Collision node has bitmaps.");
      checkState(
          content.length >= 4 && content.length % 2 == 0,
          "Collision node has array of illegal length %s.",
          content.length);
      for (int i = 0; i < content.length; i += 2) {
        Object key = content[i];
        checkState(key != null && !(key instanceof Node), "Illegal key %s in collision node.", key);
        checkState(key.hashCode() == prefix, "Key %s is in wrong collision node.", key);
        for (int j = 0; j < i; j += 2) {
          checkState(!key.equals(content[j]), "Collision node has duplicate key %s.", key);
        }
        sizeAndKeySetHash[0]++;
        sizeAndKeySetHash[1] += prefix;
      }
      return;
    }

    checkState((node.dataMap & node.nodeMap) == 0, "Branch has both entry and sub-node.");
    int payloadEnd = 2 * Integer.bitCount(node.dataMap);
    checkState(
        content.length == payloadEnd + Integer.bitCount(node.nodeMap),
        "Array length %s does not match bitmaps.",
        content.length);
    if (shift + BITS_PER_LEVEL > HASH_BITS) {
      // On the last level, there are less than 5 bits left and thus less branches.
      int branches = 1 << (HASH_BITS - shift);
      checkState(
          (node.dataMap | node.nodeMap) >>> branches == 0,
          "Node on last level has more than %s branches.",
          branches);
    }
    if (shift > 0) {
      checkState(content.length > 0, "Empty node below root.");
      checkState(!node.isSingleEntry(), "Node with only a single entry below root.");
    }

    // For both bitmaps we iterate through the set bits from lowest to highest.

    int prefixMask = (1 << shift) - 1;
    @Var int index = 0;
    for (@Var int bits = node.dataMap; bits != 0; bits &= bits - 1) {
      Object key = content[index];
      checkState(key != null && !(key instanceof Node), "Illegal key %s.", key);
      int hash = key.hashCode();
      checkState(
          (hash & prefixMask) == prefix && bitFor(hash, shift) == Integer.lowestOneBit(bits),
          "Key %s is in wrong branch.",
          key);
      sizeAndKeySetHash[0]++;
      sizeAndKeySetHash[1] += hash;
      index += 2;
    }

    index = content.length - 1;
    for (@Var int bits = node.nodeMap; bits != 0; bits &= bits - 1) {
      checkState(content[index] instanceof Node, "Missing sub-node.");
      int subPrefix = prefix | (Integer.numberOfTrailingZeros(bits) << shift);
      checkAssertions(node.subNode(index), shift + BITS_PER_LEVEL, subPrefix, sizeAndKeySetHash);
      index--;
    }
  }

  /**
   * Check the map for violation of its invariants.
   *
   * @throws IllegalStateException If any invariant is violated.
   */
  @VisibleForTesting
  @SuppressWarnings("ReferenceEquality") // there must be only one empty map
  void checkAssertions() {
    int[] sizeAndKeySetHash = new int[2];
    checkAssertions(root, 0, 0, sizeAndKeySetHash);
    checkState(
        sizeAndKeySetHash[0] == size,
        "Map has %s entries but size is %s.",
        sizeAndKeySetHash[0],
        size);
    checkState(sizeAndKeySetHash[1] == keySetHash, "Hash of key set is wrong.");
    checkState((size == 0) == (this == EMPTY_MAP), "Empty map is not the singleton.");
  }

  // modifying methods

  /**
   * Tells the caller of {@link #putAndCopy0(Node, int, int, Object, Object, PutResult)} whether the
   * key was added or was already present, which cannot be seen from the returned node, but is
   * necessary for updating size and hash of the key set. An object per call of putAndCopy is used
   * for this, because the alternatives are worse: a separate lookup before each insertion would
   * traverse the tree twice, and storing the size in each node would make all nodes larger and add
   * work on all levels of each update.
   */
  private static final class PutResult {

    /** Needs to be false before the call. */
    private boolean keyWasPresent;
  }

  @Override
  public PersistentMap<K, V> putAndCopy(K key, V value) {
    int hash = key.hashCode(); // implicit null check
    PutResult result = new PutResult();
    Node newRoot = putAndCopy0(root, 0, hash, key, value, result);

    if (newRoot == root) {
      return this;
    } else if (result.keyWasPresent) {
      return new PersistentChampMap<>(newRoot, size, keySetHash);
    } else {
      return new PersistentChampMap<>(newRoot, size + 1, keySetHash + hash);
    }
  }

  private static Node putAndCopy0(
      Node current, int shift, int hash, Object key, @Nullable Object value, PutResult result) {
    // We go down the tree along the branches selected by the hash until we find
    // - an unused branch, where we can add the entry,
    // - the same key, where we replace the value, or
    // - a different key, which we move together with the new entry into a new sub-node.
    // On the way back all nodes on the path are copied.
    // Nothing needs to be done for keeping the tree in its canonical form.

    Object[] content = current.content;

    if (shift >= HASH_BITS) {
      // Collision node, all keys in it have the same hash as the new key.
      for (int i = 0; i < content.length; i += 2) {
        if (keyEquals(key, content[i])) {
          return withValue(current, i + 1, value, result);
        }
      }
      Object[] newContent = Arrays.copyOf(content, content.length + 2);
      newContent[content.length] = key;
      newContent[content.length + 1] = value;
      return new Node(0, 0, newContent);
    }

    int bit = bitFor(hash, shift);

    if ((current.dataMap & bit) != 0) {
      // Branch contains an entry.
      int index = current.keyIndex(bit);
      Object currentKey = checkNotNull(content[index]);
      if (keyEquals(key, currentKey)) {
        return withValue(current, index + 1, value, result);
      }
      // Among lookup, insertion, and removal, this is the only place where we need the hash of a
      // key that is already in the map. So it is cheaper to recompute the hash here than to store
      // the hashes of all keys. (Apart from these operations, hashes of stored keys are computed
      // for example by hashCode() of the map, by checkAssertions(), wherever entries of one tree
      // are inserted into another tree, i.e., when the collectors combine the partial results of a
      // parallel stream in Accumulator.mergeAll() and when a deserialized map is rebuilt, and
      // wherever the keys of one map are looked up in another map, e.g., by equals() with other
      // Map implementations and by comparisons of key sets.)
      Node subNode =
          mergeTwoEntries(
              currentKey,
              content[index + 1],
              currentKey.hashCode(),
              key,
              value,
              hash,
              shift + BITS_PER_LEVEL);
      return withEntryReplacedBySubNode(current, bit, subNode);

    } else if ((current.nodeMap & bit) != 0) {
      // Branch contains a sub-node.
      int index = current.subNodeIndex(bit);
      Node subNode = current.subNode(index);
      Node newSubNode = putAndCopy0(subNode, shift + BITS_PER_LEVEL, hash, key, value, result);
      return newSubNode == subNode ? current : withSubNode(current, index, newSubNode);

    } else {
      // Branch is unused, insert the new entry between the entries of lower and higher branches.
      int index = current.keyIndex(bit);
      Object[] newContent = new Object[content.length + 2];
      System.arraycopy(content, 0, newContent, 0, index);
      newContent[index] = key;
      newContent[index + 1] = value;
      System.arraycopy(content, index, newContent, index + 2, content.length - index);
      return new Node(current.dataMap | bit, current.nodeMap, newContent);
    }
  }

  /** Return a node that differs from the given node only in the value at the given index. */
  private static Node withValue(
      Node current, int valueIndex, @Nullable Object value, PutResult result) {
    // This always keeps the old (equal) key object. This has useful implications:
    // Because we reuse the old key object, the key instance does not change and potential `==`
    // comparisons on the key at other locations still work successfully.
    // We do always use the new value object; but in case that the new value object is identical
    // to the old value object, we can reuse the existing Node object and the whole map. This also
    // enables `==` comparisons to succeed and saves some memory.
    // We do not attempt to reuse the node for equal but not identical values, because equals()
    // can be arbitrarily expensive and callers may need to have the new value object in the map.
    // This behavior also matches what JDK maps and PathCopyingPersistentTreeMap do.
    Object oldValue = current.content[valueIndex];
    result.keyWasPresent = true;
    if (oldValue == value) {
      return current;
    }
    Object[] newContent = current.content.clone();
    newContent[valueIndex] = value;
    return new Node(current.dataMap, current.nodeMap, newContent);
  }

  /** Return a node that differs from the given node only in the sub-node at the given index. */
  private static Node withSubNode(Node current, int index, Node newSubNode) {
    Object[] newContent = current.content.clone();
    newContent[index] = newSubNode;
    return new Node(current.dataMap, current.nodeMap, newContent);
  }

  /**
   * Create a tree for the level with the given shift that contains two entries with different keys
   * which are in the same branch on all levels above.
   */
  private static Node mergeTwoEntries(
      Object key0,
      @Nullable Object value0,
      int hash0,
      Object key1,
      @Nullable Object value1,
      int hash1,
      int shift) {
    if (shift >= HASH_BITS) {
      // Both hashes are fully equal. The existing entry comes first (insertion order).
      return new Node(0, 0, new Object[] {key0, value0, key1, value1});
    }

    int bit0 = bitFor(hash0, shift);
    int bit1 = bitFor(hash1, shift);
    if (bit0 == bit1) {
      // The keys need to be distinguished on a deeper level, here we only add a link to it.
      Node subNode =
          mergeTwoEntries(key0, value0, hash0, key1, value1, hash1, shift + BITS_PER_LEVEL);
      return new Node(0, bit0, new Object[] {subNode});
    }

    // Entries are ordered by their branch, and the highest bit would be negative as int.
    if (Integer.compareUnsigned(bit0, bit1) < 0) {
      return new Node(bit0 | bit1, 0, new Object[] {key0, value0, key1, value1});
    } else {
      return new Node(bit0 | bit1, 0, new Object[] {key1, value1, key0, value0});
    }
  }

  /**
   * Return a copy of the given node where the entry in the branch with the given bit is replaced by
   * a sub-node. Only one new array is allocated for this, i.e., the entry is not removed and the
   * sub-node added in two separate steps that would each create an array.
   */
  private static Node withEntryReplacedBySubNode(Node current, int bit, Node subNode) {
    Object[] content = current.content;
    int oldIndex = current.keyIndex(bit);
    Object[] newContent = new Object[content.length - 1];
    // The new position is computed like in Node.subNodeIndex(), but for the new array.
    int newIndex = newContent.length - 1 - Integer.bitCount(current.nodeMap & (bit - 1));

    // The slots between the removed entry and the added sub-node move forwards by 2 slots,
    // the sub-nodes behind the added sub-node move forwards by 1 slot.
    System.arraycopy(content, 0, newContent, 0, oldIndex);
    System.arraycopy(content, oldIndex + 2, newContent, oldIndex, newIndex - oldIndex);
    newContent[newIndex] = subNode;
    System.arraycopy(
        content, newIndex + 2, newContent, newIndex + 1, newContent.length - newIndex - 1);
    return new Node(current.dataMap ^ bit, current.nodeMap | bit, newContent);
  }

  /**
   * Return a copy of the given node where the sub-node in the branch with the given bit is replaced
   * by an entry. This is the inverse of {@link #withEntryReplacedBySubNode(Node, int, Node)}.
   */
  private static Node withSubNodeReplacedByEntry(
      Node current, int bit, @Nullable Object key, @Nullable Object value) {
    Object[] content = current.content;
    int oldIndex = current.subNodeIndex(bit);
    int newIndex = current.keyIndex(bit);
    Object[] newContent = new Object[content.length + 1];

    // The slots between the added entry and the removed sub-node move backwards by 2 slots,
    // the sub-nodes behind the removed sub-node move backwards by 1 slot.
    System.arraycopy(content, 0, newContent, 0, newIndex);
    newContent[newIndex] = key;
    newContent[newIndex + 1] = value;
    System.arraycopy(content, newIndex, newContent, newIndex + 2, oldIndex - newIndex);
    System.arraycopy(
        content, oldIndex + 1, newContent, oldIndex + 2, content.length - oldIndex - 1);
    return new Node(current.dataMap | bit, current.nodeMap ^ bit, newContent);
  }

  @Override
  public PersistentMap<K, V> removeAndCopy(Object key) {
    int hash = key.hashCode(); // implicit null check
    Node newRoot = removeAndCopy0(root, 0, hash, key);

    // The tree changes if and only if the key was present.
    if (newRoot == root) {
      return this;
    } else if (size == 1) {
      return of();
    } else {
      return new PersistentChampMap<>(newRoot, size - 1, keySetHash - hash);
    }
  }

  private static Node removeAndCopy0(Node current, int shift, int hash, Object key) {
    // Removing is the exact inverse of inserting, such that the tree for a given set of keys always
    // has the same shape, no matter how it was created (the canonical form, on which equals()
    // relies). This means that a sub-node that is left with only one entry has to be replaced by
    // this entry in the closest ancestor that has further entries or sub-nodes (or in the root).
    //
    // A sub-node tells its parent that this is necessary by returning a node for which
    // Node.isSingleEntry() holds. Such a node never remains in the tree below the root.
    // Its parent either uses the entry in it instead of the sub-node, or (if the parent has nothing
    // else) returns the same node further upwards. Because the latter can continue up to the root,
    // where the returned node becomes the new root, the bitmap of such a node is always the one
    // that it needs as root, i.e., for shift 0. No other node needs this bitmap.
    //
    // All these decisions are made using only the bitmaps and the array length of a single node.

    Object[] content = current.content;

    if (shift >= HASH_BITS) {
      // Collision node, all keys in it have the same hash as the key to remove.
      for (int i = 0; i < content.length; i += 2) {
        if (keyEquals(key, content[i])) {
          if (content.length == 4) {
            // Only one other entry is left, which is at index 0 or 2.
            return new Node(bitFor(hash, 0), 0, new Object[] {content[2 - i], content[3 - i]});
          }
          return new Node(0, 0, withoutEntry(content, i));
        }
      }
      return current;
    }

    int bit = bitFor(hash, shift);

    if ((current.dataMap & bit) != 0) {
      // Branch contains an entry.
      int index = current.keyIndex(bit);
      if (!keyEquals(key, content[index])) {
        return current;
      }
      if (shift > 0 && current.nodeMap == 0 && content.length == 4) {
        // Only one other entry is left, which is at index 0 or 2. Its key is in the same branch
        // as the removed key on all levels above, so we can use the latter's hash for the bitmap.
        return new Node(bitFor(hash, 0), 0, new Object[] {content[2 - index], content[3 - index]});
      }
      return new Node(current.dataMap ^ bit, current.nodeMap, withoutEntry(content, index));

    } else if ((current.nodeMap & bit) != 0) {
      // Branch contains a sub-node.
      int index = current.subNodeIndex(bit);
      Node subNode = current.subNode(index);
      Node newSubNode = removeAndCopy0(subNode, shift + BITS_PER_LEVEL, hash, key);
      if (newSubNode == subNode) {
        return current;
      }
      if (newSubNode.isSingleEntry()) {
        if (content.length == 1) {
          // This node has nothing else, so the entry belongs even further upwards.
          return newSubNode;
        }
        return withSubNodeReplacedByEntry(
            current, bit, newSubNode.content[0], newSubNode.content[1]);
      }
      return withSubNode(current, index, newSubNode);

    } else {
      // Branch is unused.
      return current;
    }
  }

  /** Return a copy of the array without the two slots starting at the given index. */
  private static @Nullable Object[] withoutEntry(@Nullable Object[] content, int index) {
    Object[] newContent = new Object[content.length - 2];
    System.arraycopy(content, 0, newContent, 0, index);
    System.arraycopy(content, index + 2, newContent, index, newContent.length - index);
    return newContent;
  }

  @Override
  public PersistentMap<K, V> empty() {
    return of();
  }

  // read operations

  /**
   * {@inheritDoc}
   *
   * <p>Because this map supports <code>null</code> values, a result of <code>null</code> does not
   * imply that the key is missing. Use {@link #containsKey(Object)} to distinguish these cases.
   */
  @Override
  @SuppressWarnings("unchecked")
  public @Nullable V get(Object key) {
    return (V) find(root, key, key.hashCode(), null);
  }

  @Override
  @SuppressWarnings("unchecked")
  public V getOrDefault(Object key, V defaultValue) {
    return (V) find(root, key, key.hashCode(), defaultValue);
  }

  @Override
  public boolean containsKey(Object key) {
    // We cannot compare the result of get() against null because of null values.
    // The root node is an object that can never be a value in this map.
    return find(root, key, key.hashCode(), root) != root;
  }

  @Override
  public int size() {
    return size;
  }

  @Override
  public boolean isEmpty() {
    return size == 0;
  }

  @Override
  @SuppressFBWarnings(
      value = "DCN_NULLPOINTER_EXCEPTION",
      justification = "exceptions of unknown implementations of Map, as in java.util.AbstractMap")
  public boolean equals(@Nullable Object obj) {
    if (obj == this) {
      return true;
    }
    if (obj instanceof PersistentChampMap<?, ?> other) {
      return size == other.size
          && keySetHash == other.keySetHash
          && equalTrees(root, other.root, 0);
    }
    if (!(obj instanceof Map<?, ?> other) || size != other.size()) {
      return false;
    }
    // The same strategy as in java.util.AbstractMap.
    try {
      return allEntriesContainedIn(root, other);
    } catch (ClassCastException | NullPointerException unused) {
      // The other map does not support our kind of keys.
      return false;
    }
  }

  private static boolean equalTrees(Node node1, Node node2, int shift) {
    // Because of the canonical form of the trees (cf. removeAndCopy0), two equal maps have the same
    // keys in the same nodes, so we never need to search for a key in a different node and can
    // stop as soon as two nodes differ. Furthermore, we can skip all shared subtrees.
    // Only the order of the entries in collision nodes depends on how the map was created.
    if (node1 == node2) {
      return true;
    }
    Object[] content1 = node1.content;
    Object[] content2 = node2.content;
    if (node1.dataMap != node2.dataMap
        || node1.nodeMap != node2.nodeMap
        || content1.length != content2.length) {
      return false;
    }

    if (shift >= HASH_BITS) {
      // Collision nodes are compared as sets of entries. As they do not contain duplicate keys
      // and have the same size, it suffices to find all entries of one node in the other node.
      nextEntry:
      for (int i = 0; i < content1.length; i += 2) {
        Object key = checkNotNull(content1[i]);
        for (int j = 0; j < content2.length; j += 2) {
          if (keyEquals(key, content2[j])) {
            if (Objects.equals(content1[i + 1], content2[j + 1])) {
              continue nextEntry;
            }
            return false;
          }
        }
        return false;
      }
      return true;
    }

    int payloadEnd = node1.payloadEnd();
    for (int i = 0; i < payloadEnd; i++) {
      // compares keys and values alike, keys are never null
      if (!Objects.equals(content1[i], content2[i])) {
        return false;
      }
    }
    for (int i = payloadEnd; i < content1.length; i++) {
      if (!equalTrees(node1.subNode(i), node2.subNode(i), shift + BITS_PER_LEVEL)) {
        return false;
      }
    }
    return true;
  }

  private static boolean allEntriesContainedIn(Node node, Map<?, ?> other) {
    Object[] content = node.content;
    int payloadEnd = node.payloadEnd();
    for (int i = 0; i < payloadEnd; i += 2) {
      Object key = content[i];
      Object value = content[i + 1];
      if (value == null) {
        if (other.get(key) != null || !other.containsKey(key)) {
          return false;
        }
      } else if (!value.equals(other.get(key))) {
        return false;
      }
    }
    for (int i = payloadEnd; i < content.length; i++) {
      if (!allEntriesContainedIn(node.subNode(i), other)) {
        return false;
      }
    }
    return true;
  }

  @Override
  public int hashCode() {
    @Var int result = hashCode;
    if (result == 0 && !hashCodeIsZero) {
      result = hashCode0(root);
      // Write only one of the fields, cf. the comment at their declaration.
      if (result == 0) {
        hashCodeIsZero = true;
      } else {
        hashCode = result;
      }
    }
    return result;
  }

  private static int hashCode0(Node node) {
    Object[] content = node.content;
    int payloadEnd = node.payloadEnd();
    @Var int result = 0;
    for (int i = 0; i < payloadEnd; i += 2) {
      result += Objects.hashCode(content[i]) ^ Objects.hashCode(content[i + 1]);
    }
    for (int i = payloadEnd; i < content.length; i++) {
      result += hashCode0(node.subNode(i));
    }
    return result;
  }

  @Override
  @SuppressWarnings("unchecked")
  public void forEach(BiConsumer<? super K, ? super V> action) {
    forEach0(root, (BiConsumer<Object, Object>) checkNotNull(action));
  }

  // Same order as the iterators, but does not need to create entry objects or an iterator.
  private static void forEach0(Node node, BiConsumer<Object, Object> action) {
    Object[] content = node.content;
    int payloadEnd = node.payloadEnd();
    for (int i = 0; i < payloadEnd; i += 2) {
      action.accept(content[i], content[i + 1]);
    }
    for (int i = content.length - 1; i >= payloadEnd; i--) {
      forEach0(node.subNode(i), action);
    }
  }

  @Override
  public Set<Entry<K, V>> entrySet() {
    return new EntrySet<>(this);
  }

  @Override
  public Set<K> keySet() {
    return new KeySet<>(this);
  }

  // We do not use the generic view of the super class, because it iterates over entrySet()
  // and thus creates an entry object per element, also for containsValue().
  @Override
  public Collection<V> values() {
    return new Values<>(this);
  }

  private static final class EntrySet<K, V extends @Nullable Object>
      extends AbstractSet<Map.Entry<K, V>> implements Serializable {

    private static final long serialVersionUID = 6030173535923040921L;

    private final PersistentChampMap<K, V> map;

    EntrySet(PersistentChampMap<K, V> pMap) {
      map = pMap;
    }

    @Override
    public Iterator<Map.Entry<K, V>> iterator() {
      return new EntryIterator<>(map.root);
    }

    @Override
    public int size() {
      return map.size;
    }

    @Override
    public boolean contains(@Nullable Object obj) {
      if (!(obj instanceof Map.Entry<?, ?> entry)) {
        return false;
      }
      Node root = map.root; // a marker object that is never a value, like in containsKey()
      Object key = checkNotNull(entry.getKey());
      Object value = find(root, key, key.hashCode(), root);
      return value != root && Objects.equals(value, entry.getValue());
    }

    @Override
    public boolean equals(@Nullable Object obj) {
      if (obj instanceof EntrySet<?, ?> other) {
        return map.equals(other.map); // faster than the generic comparison
      }
      return super.equals(obj);
    }

    @Override
    public int hashCode() {
      return map.hashCode(); // defined in the same way, but cached
    }
  }

  private static final class KeySet<K> extends AbstractSet<K> implements Serializable {

    private static final long serialVersionUID = -1487103722947718105L;

    private final PersistentChampMap<K, ?> map;

    KeySet(PersistentChampMap<K, ?> pMap) {
      map = pMap;
    }

    @Override
    public Iterator<K> iterator() {
      return new KeyIterator<>(map.root);
    }

    @Override
    public int size() {
      return map.size;
    }

    @Override
    public boolean contains(Object obj) {
      return map.containsKey(obj);
    }

    @Override
    @SuppressWarnings("RedundantOverride") // to document that using super.equals is intended
    public boolean equals(@Nullable Object obj) {
      return super.equals(obj);
    }

    @Override
    public int hashCode() {
      return map.keySetHash;
    }
  }

  private static final class Values<V extends @Nullable Object> extends AbstractCollection<V>
      implements Serializable {

    private static final long serialVersionUID = 2946870529473012457L;

    private final PersistentChampMap<?, V> map;

    Values(PersistentChampMap<?, V> pMap) {
      map = pMap;
    }

    @Override
    public Iterator<V> iterator() {
      return new ValueIterator<>(map.root);
    }

    @Override
    public int size() {
      return map.size;
    }
  }

  /**
   * Iterator over all entries in a tree. For each node, it first returns the entries of the node
   * itself in the order in which they are stored, and then the entries of all sub-nodes in
   * ascending order of their branches.
   *
   * @param <T> The type of elements that are created from the entries.
   */
  private abstract static class TreeIterator<T> extends UnmodifiableIterator<T> {

    // The entries of the current node. The iterator is at its end if nextIndex == payloadEnd.
    private @Nullable Object[] content;
    private int nextIndex; // index of next key to return
    private int payloadEnd;

    // The stack of nodes that have sub-nodes that still need to be visited, and for each of them
    // the index of the next sub-node to visit. Only bitmap nodes have sub-nodes, so the number of
    // levels of bitmap nodes is the maximal size of the stack and we can avoid a growing stack.
    private final Node[] nodeStack = new Node[BITMAP_LEVELS];
    private final int[] nextSubNodeIndex = new int[BITMAP_LEVELS];
    private int stackSize = 0;

    TreeIterator(Node root) {
      content = root.content; // just for definite assignment
      enterNode(root);
      moveToNextEntry();
    }

    private void enterNode(Node node) {
      content = node.content;
      nextIndex = 0;
      payloadEnd = node.payloadEnd();
      if (payloadEnd < content.length) {
        // Node has sub-nodes, to which we need to come back later. The first is the last in array.
        nodeStack[stackSize] = node;
        nextSubNodeIndex[stackSize] = content.length - 1;
        stackSize++;
      }
    }

    /** Establish the invariant that the current node has a next entry (if there is any at all). */
    private void moveToNextEntry() {
      while (nextIndex == payloadEnd && stackSize > 0) {
        Node node = nodeStack[stackSize - 1];
        int index = nextSubNodeIndex[stackSize - 1]--;
        if (index == node.payloadEnd()) {
          // This is the last sub-node of the node.
          stackSize--;
        }
        enterNode(node.subNode(index));
      }
    }

    @Override
    public final boolean hasNext() {
      return nextIndex < payloadEnd;
    }

    @Override
    public final T next() {
      if (nextIndex >= payloadEnd) {
        throw new NoSuchElementException();
      }
      Object key = content[nextIndex];
      Object value = content[nextIndex + 1];
      nextIndex += 2;
      moveToNextEntry();
      return createElement(key, value);
    }

    abstract T createElement(@Nullable Object key, @Nullable Object value);
  }

  private static final class EntryIterator<K, V extends @Nullable Object>
      extends TreeIterator<Map.Entry<K, V>> {

    EntryIterator(Node root) {
      super(root);
    }

    @Override
    @SuppressWarnings("unchecked")
    Map.Entry<K, V> createElement(@Nullable Object key, @Nullable Object value) {
      // Map.entry() cannot be used because it does not support null values.
      return Maps.immutableEntry((K) key, (V) value);
    }
  }

  private static final class KeyIterator<K> extends TreeIterator<K> {

    KeyIterator(Node root) {
      super(root);
    }

    @Override
    @SuppressWarnings("unchecked")
    K createElement(@Nullable Object key, @Nullable Object value) {
      return (K) key;
    }
  }

  private static final class ValueIterator<V extends @Nullable Object> extends TreeIterator<V> {

    ValueIterator(Node root) {
      super(root);
    }

    @Override
    @SuppressWarnings("unchecked")
    V createElement(@Nullable Object key, @Nullable Object value) {
      return (V) value;
    }
  }

  // serialization

  // The shape of the tree depends on the hash codes of the keys, and hash codes are not the same
  // in every JVM for all classes (for example for enums and for classes that inherit
  // Object.hashCode()). Thus we must not serialize the tree as it is: after deserialization, keys
  // could be in the wrong branch and would not be found. Instead we serialize only the entries
  // and build a new tree on deserialization.
  //
  // A consequence of using a replacement object is that cycles through the map are restored
  // correctly only in one of two cases. If a key or value (directly or indirectly) refers to the
  // map that contains it, and the map is serialized before the object with this reference, then
  // this reference is deserialized while the entries of the proxy are still being read, i.e.,
  // before readResolve() has created the map. The reference then refers to the proxy instead of
  // the map: deserialization fails with an exception (for example a ClassCastException) if the
  // proxy cannot be assigned to the type of the referring field, and otherwise (for example for a
  // field of type Object) the proxy silently stays there. If the object with the reference is
  // serialized first, the map is read completely and replaced by readResolve() before the
  // reference is set, so the reference is correct. However, readResolve() then builds the tree
  // while this object is not yet completely deserialized. If hashCode() or equals() of a key
  // depend on it, the key is put into the wrong branch and is not found afterwards.

  private Object writeReplace() {
    return new SerializationProxy(this);
  }

  /**
   * Prevent deserialization of instances that were not written by {@link #writeReplace()}.
   *
   * @param stream ignored
   */
  private void readObject(ObjectInputStream stream) throws InvalidObjectException {
    throw new InvalidObjectException("Proxy required");
  }

  private static final class SerializationProxy implements Serializable {

    private static final long serialVersionUID = 6316483437018225273L;

    /**
     * All entries, as alternating keys and values in iteration order. The array itself is null only
     * if an instance is deserialized from invalid data.
     */
    @SuppressWarnings("serial") // This class only needs to be serializable if keys and values are.
    private final @Nullable Object @Nullable [] entries;

    SerializationProxy(PersistentChampMap<?, ?> map) {
      Object[] allEntries = new Object[2 * map.size];
      int[] index = {0};
      forEach0(
          map.root,
          (key, value) -> {
            allEntries[index[0]++] = key;
            allEntries[index[0]++] = value;
          });
      entries = allEntries;
    }

    private Object readResolve() throws InvalidObjectException {
      if (entries == null || entries.length % 2 != 0) {
        throw new InvalidObjectException("Invalid entries");
      }
      Accumulator<Object, @Nullable Object> result = new Accumulator<>(null);
      for (int i = 0; i < entries.length; i += 2) {
        Object key = entries[i];
        if (key == null) {
          throw new InvalidObjectException("Null key");
        }
        if (!result.put(key, entries[i + 1])) {
          throw new InvalidObjectException("Duplicate key");
        }
      }
      return result.build();
    }
  }
}

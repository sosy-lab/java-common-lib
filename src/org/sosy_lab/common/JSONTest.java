// This file is part of SoSy-Lab Common,
// a library of useful utilities:
// https://github.com/sosy-lab/java-common-lib
//
// SPDX-FileCopyrightText: 2026 Dirk Beyer <https://www.sosy-lab.org>
//
// SPDX-License-Identifier: Apache-2.0

package org.sosy_lab.common;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Lists;
import com.google.common.primitives.ImmutableDoubleArray;
import com.google.common.primitives.ImmutableIntArray;
import com.google.common.primitives.ImmutableLongArray;
import java.io.IOException;
import java.io.NotSerializableException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

@SuppressWarnings("IdentifierName")
public class JSONTest {

  @Rule public TemporaryFolder tempDir = new TemporaryFolder();

  private @Nullable Path tempPath;

  @Before
  public void setUp() throws Exception {
    tempPath = tempDir.getRoot().toPath();
  }

  @After
  public void tearDown() throws Exception {
    tempPath = null;
  }

  // Utility method to convert an object to JSON string
  private static String jsonString(@Nullable Object value) throws IOException {
    StringWriter writer = new StringWriter();
    JSON.writeJSONString(value, writer);
    return writer.toString();
  }

  @Test
  public void nullValue() throws IOException {
    assertThat(jsonString(null)).isEqualTo("null");
  }

  @Test
  public void charSequence() throws IOException {
    assertThat(jsonString("test")).isEqualTo("\"test\"");
  }

  @Test
  public void charSequence_withEscaping() throws IOException {
    assertThat(jsonString("test\"quote\\back\nnewline\ttab"))
        .isEqualTo("\"test\\\"quote\\\\back\\nnewline\\ttab\"");
  }

  @Test
  public void charSequence_withUnicodeControlChars() throws IOException {
    assertThat(jsonString("test\u0001\u001F")).isEqualTo("\"test\\u0001\\u001F\"");
  }

  @Test
  public void charSequence_withUnicodeNonAscii() throws IOException {
    assertThat(jsonString("test\u0080\u00FF")).isEqualTo("\"test\\u0080\u00FF\"");
  }

  @Test
  public void charSequence_withUnicodeSpecialRange() throws IOException {
    assertThat(jsonString("test\u2000\u20FF")).isEqualTo("\"test\\u2000\\u20FF\"");
  }

  @Test
  public void double_number() throws IOException {
    assertThat(jsonString(3.14)).isEqualTo("3.14");
  }

  @Test
  public void double_infinity() throws IOException {
    assertThat(jsonString(Double.POSITIVE_INFINITY)).isEqualTo("null");
  }

  @Test
  public void double_nan() throws IOException {
    assertThat(jsonString(Double.NaN)).isEqualTo("null");
  }

  @Test
  public void float_numberalue() throws IOException {
    assertThat(jsonString(2.71f)).isEqualTo("2.71");
  }

  @Test
  public void float_infinity() throws IOException {
    assertThat(jsonString(Float.POSITIVE_INFINITY)).isEqualTo("null");
  }

  @Test
  public void float_nan() throws IOException {
    assertThat(jsonString(Float.NaN)).isEqualTo("null");
  }

  @Test
  public void integer() throws IOException {
    assertThat(jsonString(42)).isEqualTo("42");
  }

  @Test
  public void long_number() throws IOException {
    assertThat(jsonString(123456789L)).isEqualTo("123456789");
  }

  @Test
  public void boolean_true() throws IOException {
    assertThat(jsonString(true)).isEqualTo("true");
  }

  @Test
  public void boolean_false() throws IOException {
    assertThat(jsonString(false)).isEqualTo("false");
  }

  @Test
  public void map() throws IOException {
    ImmutableMap<String, Object> map = ImmutableMap.of("key1", "value1", "key2", 42, "key3", true);
    assertThat(jsonString(map)).isEqualTo("{\"key1\":\"value1\",\"key2\":42,\"key3\":true}");
  }

  @Test
  public void map_withNullKey() throws IOException {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put(null, "value");
    assertThat(jsonString(map)).isEqualTo("{\"null\":\"value\"}");
  }

  @Test
  public void list() throws IOException {
    List<Object> list = Lists.newArrayList("string", 42, true, null);
    assertThat(jsonString(list)).isEqualTo("[\"string\",42,true,null]");
  }

  @Test
  public void emptyList() throws IOException {
    List<Object> list = new ArrayList<>();
    assertThat(jsonString(list)).isEqualTo("[]");
  }

  @Test
  public void path() throws IOException {
    Path path = tempPath.resolve("test.txt");
    // Backslashes (path separator on Windows) and slashes are escaped in JSON.
    String escapedPath = path.toString().replace("\\", "\\\\").replace("/", "\\/");
    assertThat(jsonString(path)).isEqualTo("\"" + escapedPath + "\"");
  }

  @Test
  public void immutableDoubleArray() throws IOException {
    ImmutableDoubleArray array = ImmutableDoubleArray.of(1.1, 2.2, 3.3);
    assertThat(jsonString(array)).isEqualTo("[1.1,2.2,3.3]");
  }

  @Test
  public void immutableIntArray() throws IOException {
    ImmutableIntArray array = ImmutableIntArray.of(1, 2, 3);
    assertThat(jsonString(array)).isEqualTo("[1,2,3]");
  }

  @Test
  public void immutableLongArray() throws IOException {
    ImmutableLongArray array = ImmutableLongArray.of(1L, 2L, 3L);
    assertThat(jsonString(array)).isEqualTo("[1,2,3]");
  }

  @Test
  public void unsupportedType() {
    Object unsupported = new Object() {};

    NotSerializableException e =
        assertThrows(NotSerializableException.class, () -> jsonString(unsupported));
    assertThat(e).hasMessageThat().contains("cannot be written as JSON");
  }

  @Test
  public void toFile() throws IOException {
    Path file = tempPath.resolve("test.json");
    JSON.writeJSONString("test", file);
    assertThat(Files.readString(file)).isEqualTo("\"test\"");
  }

  @Test
  public void toFile_withEscaping() throws IOException {
    Path file = tempPath.resolve("test.json");
    JSON.writeJSONString("test\"quote", file);
    assertThat(Files.readString(file)).isEqualTo("\"test\\\"quote\"");
  }

  @Test
  public void nestedStructure() throws IOException {
    ImmutableList<Object> list = ImmutableList.of(1, 2, 3);
    ImmutableMap<String, Object> map = ImmutableMap.of("list", list, "string", "test");

    assertThat(jsonString(map)).isEqualTo("{\"list\":[1,2,3],\"string\":\"test\"}");
  }

  @Test
  public void deeplyNestedStructure() throws IOException {
    ImmutableMap<String, Object> innerMap = ImmutableMap.of("inner", "value");
    ImmutableList<Object> list = ImmutableList.of(1, 2);
    ImmutableMap<String, Object> outerMap = ImmutableMap.of("innerMap", innerMap, "list", list);

    assertThat(jsonString(outerMap))
        .isEqualTo("{\"innerMap\":{\"inner\":\"value\"},\"list\":[1,2]}");
  }

  @Test
  public void withNullInList() throws IOException {
    List<Object> list = Lists.newArrayList("a", null, "b");
    assertThat(jsonString(list)).isEqualTo("[\"a\",null,\"b\"]");
  }

  @Test
  public void withNullInMap() throws IOException {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("key1", "value1");
    map.put("key2", null);
    assertThat(jsonString(map)).isEqualTo("{\"key1\":\"value1\",\"key2\":null}");
  }

  @Test
  public void emptyMap() throws IOException {
    Map<String, Object> map = new LinkedHashMap<>();
    assertThat(jsonString(map)).isEqualTo("{}");
  }

  @Test
  public void withSpecialCharacters() throws IOException {
    assertThat(jsonString("test\u0000\u001F\u007F\u009F"))
        .isEqualTo("\"test\\u0000\\u001F\\u007F\\u009F\"");
  }

  @Test
  public void withSlash() throws IOException {
    assertThat(jsonString("path/to/file")).isEqualTo("\"path\\/to\\/file\"");
  }

  @Test
  public void withBackslash() throws IOException {
    assertThat(jsonString("C:\\path\\to\\file")).isEqualTo("\"C:\\\\path\\\\to\\\\file\"");
  }
}

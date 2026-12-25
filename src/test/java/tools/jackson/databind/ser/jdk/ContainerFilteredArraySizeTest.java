package tools.jackson.databind.ser.jdk;

import java.io.StringWriter;
import java.util.*;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.annotation.JsonInclude;

import tools.jackson.core.JsonGenerator;
import tools.jackson.core.TokenStreamContext;
import tools.jackson.core.util.JsonGeneratorDelegate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.testutil.DatabindTestUtil;

import static org.junit.jupiter.api.Assertions.*;

public class ContainerFilteredArraySizeTest extends DatabindTestUtil
{
    private static final int UNKNOWN_SIZE = -1;

    enum Size { SMALL, MEDIUM, LARGE }

    static class SuppressSmallFilter {
        @Override
        public boolean equals(Object other) {
            return other == Size.SMALL;
        }
    }

    static class Containers {
        @JsonInclude(content = JsonInclude.Include.NON_NULL)
        public Set<Object> objectSet; // CollectionSerializer
        @JsonInclude(content = JsonInclude.Include.NON_ABSENT)
        public List<Object> objectList; // IndexedListSerializer
        @JsonInclude(content = JsonInclude.Include.NON_EMPTY)
        public Set<String> stringSet; // StringCollectionSerializer
        @JsonInclude(content = JsonInclude.Include.NON_EMPTY)
        public List<String> stringList; // IndexedStringListSerializer
        @JsonInclude(content = JsonInclude.Include.CUSTOM,
                contentFilter = SuppressSmallFilter.class)
        public EnumSet<Size> enums; // EnumSetSerializer
        @JsonInclude(content = JsonInclude.Include.NON_NULL)
        public Object[] objects; // ObjectArraySerializer
        @JsonInclude(content = JsonInclude.Include.NON_EMPTY)
        public String[] strings; // StringArraySerializer

        @JsonInclude(content = JsonInclude.Include.NON_DEFAULT)
        public boolean[] booleans;
        @JsonInclude(content = JsonInclude.Include.NON_DEFAULT)
        public short[] shorts;
        @JsonInclude(content = JsonInclude.Include.NON_DEFAULT)
        public int[] ints;
        @JsonInclude(content = JsonInclude.Include.NON_DEFAULT)
        public long[] longs;
        @JsonInclude(content = JsonInclude.Include.NON_DEFAULT)
        public float[] floats;
        @JsonInclude(content = JsonInclude.Include.NON_DEFAULT)
        public double[] doubles;

        // Each 0 represents an element to suppress; 1 and 2 are retained.
        Containers(int... values) {
            objectList = new ArrayList<>();
            stringList = new ArrayList<>();
            enums = EnumSet.noneOf(Size.class);
            booleans = new boolean[values.length];
            shorts = new short[values.length];
            ints = values.clone();
            longs = new long[values.length];
            floats = new float[values.length];
            doubles = new double[values.length];
            for (int i = 0; i < values.length; ++i) {
                int v = values[i];
                objectList.add((v == 0) ? null : v);
                stringList.add((v == 0) ? "" : String.valueOf(v));
                enums.add(Size.values()[v]);
                booleans[i] = (v != 0);
                shorts[i] = (short) v;
                longs[i] = v;
                floats[i] = v;
                doubles[i] = v;
            }
            objectSet = new LinkedHashSet<>(objectList);
            stringSet = new LinkedHashSet<>(stringList);
            objects = objectList.toArray();
            strings = stringList.toArray(new String[0]);
        }
    }

    record ArrayStart(int declaredLen, boolean hasValue, boolean bulk) { }

    static class ArraySizeSpy extends JsonGeneratorDelegate {
        final Map<String, ArrayStart> starts = new LinkedHashMap<>();
        final Map<String, Integer> actualCounts = new LinkedHashMap<>();

        ArraySizeSpy(JsonGenerator delegate) {
            super(delegate);
        }

        private void recordStart(int declaredLen, boolean hasValue, boolean bulk) {
            String name = streamWriteContext().currentName();
            assertNull(starts.put(name, new ArrayStart(declaredLen, hasValue, bulk)), name);
        }

        @Override
        public JsonGenerator writeStartArray(Object value, int len) {
            recordStart(len, value != null, false);
            return super.writeStartArray(value, len);
        }

        @Override
        public JsonGenerator writeStartArray(Object value) {
            recordStart(UNKNOWN_SIZE, value != null, false);
            return super.writeStartArray(value);
        }

        @Override
        public JsonGenerator writeStartArray() {
            recordStart(UNKNOWN_SIZE, false, false);
            return super.writeStartArray();
        }

        @Override
        public JsonGenerator writeEndArray() {
            TokenStreamContext array = streamWriteContext();
            actualCounts.put(array.getParent().currentName(), array.getEntryCount());
            return super.writeEndArray();
        }

        @Override
        public JsonGenerator writeArray(int[] value, int offset, int len) {
            recordStart(len, value != null, true);
            return super.writeArray(value, offset, len);
        }

        @Override
        public JsonGenerator writeArray(long[] value, int offset, int len) {
            recordStart(len, value != null, true);
            return super.writeArray(value, offset, len);
        }

        @Override
        public JsonGenerator writeArray(double[] value, int offset, int len) {
            recordStart(len, value != null, true);
            return super.writeArray(value, offset, len);
        }
    }

    private static final ObjectMapper UNFILTERED = jsonMapperBuilder()
            .disable(SerializationFeature.APPLY_JSON_INCLUDE_FOR_CONTAINERS)
            .build();

    private static final ObjectMapper FILTERED = jsonMapperBuilder()
            .enable(SerializationFeature.APPLY_JSON_INCLUDE_FOR_CONTAINERS)
            .build();

    private static final String MIXED_JSON = """
            {
                "objectSet": [null, 1, 2], "objectList": [null, 1, 2],
                "stringSet": ["", "1", "2"], "stringList": ["", "1", "2"],
                "enums": ["SMALL", "MEDIUM", "LARGE"],
                "objects": [null, 1, 2], "strings": ["", "1", "2"],
                "booleans": [false, true, true], "shorts": [0, 1, 2],
                "ints": [0, 1, 2], "longs": [0, 1, 2],
                "floats": [0.0, 1.0, 2.0], "doubles": [0.0, 1.0, 2.0]
            }
            """;

    private static final String RETAINED_JSON = """
            {
                "objectSet": [1, 2], "objectList": [1, 2],
                "stringSet": ["1", "2"], "stringList": ["1", "2"],
                "enums": ["MEDIUM", "LARGE"],
                "objects": [1, 2], "strings": ["1", "2"],
                "booleans": [true, true], "shorts": [1, 2],
                "ints": [1, 2], "longs": [1, 2],
                "floats": [1.0, 2.0], "doubles": [1.0, 2.0]
            }
            """;

    private static final String EMPTY_JSON = """
            {
                "objectSet": [], "objectList": [],
                "stringSet": [], "stringList": [],
                "enums": [], "objects": [], "strings": [],
                "booleans": [], "shorts": [], "ints": [], "longs": [],
                "floats": [], "doubles": []
            }
            """;

    @Test
    void filteringDisabled() {
        assertArraySizes(UNFILTERED, new Containers(0, 1, 2), MIXED_JSON, 3, 3);
    }

    @Test
    void filteringEnabledWithoutInclusion() {
        ObjectMapper mapper = jsonMapperBuilder()
                .enable(SerializationFeature.APPLY_JSON_INCLUDE_FOR_CONTAINERS)
                .disable(MapperFeature.USE_ANNOTATIONS)
                .build();
        assertArraySizes(mapper, new Containers(0, 1, 2), MIXED_JSON, 3, 3);
    }

    @Test
    void filteringSuppressesElements() {
        assertArraySizes(FILTERED, new Containers(0, 1, 2), RETAINED_JSON, UNKNOWN_SIZE, 2);
    }

    @Test
    void filteringRetainsAllElements() {
        assertArraySizes(FILTERED, new Containers(1, 2), RETAINED_JSON, UNKNOWN_SIZE, 2);
    }

    @Test
    void emptyContainersWithFiltering() {
        assertArraySizes(FILTERED, new Containers(), EMPTY_JSON, 0, 0);
    }

    @Test
    void emptyContainersWithoutFiltering() {
        assertArraySizes(UNFILTERED, new Containers(), EMPTY_JSON, 0, 0);
    }

    @Test
    void filteredSingletonsWithUnwrapping() {
        ObjectMapper mapper = jsonMapperBuilder()
                .enable(SerializationFeature.APPLY_JSON_INCLUDE_FOR_CONTAINERS,
                        SerializationFeature.WRITE_SINGLE_ELEM_ARRAYS_UNWRAPPED)
                .build();
        assertArraySizes(mapper, new Containers(0), EMPTY_JSON, UNKNOWN_SIZE, 0);
    }

    @Test
    void retainedSingletonsWithUnwrapping() {
        ObjectMapper mapper = jsonMapperBuilder()
                .enable(SerializationFeature.APPLY_JSON_INCLUDE_FOR_CONTAINERS,
                        SerializationFeature.WRITE_SINGLE_ELEM_ARRAYS_UNWRAPPED)
                .build();
        StringWriter out = new StringWriter();
        ArraySizeSpy spy = new ArraySizeSpy(mapper.createGenerator(out));
        try (spy) {
            mapper.writeValue(spy, new Containers(1));
        }
        assertEquals(mapper.readTree("""
                {
                    "objectSet": 1, "objectList": 1,
                    "stringSet": "1", "stringList": "1",
                    "enums": "MEDIUM", "objects": 1, "strings": "1",
                    "booleans": true, "shorts": 1, "ints": 1, "longs": 1,
                    "floats": 1.0, "doubles": 1.0
                }
                """), mapper.readTree(out.toString()));
        assertTrue(spy.starts.isEmpty());
    }

    private void assertArraySizes(ObjectMapper mapper, Containers value,
            String expectedJson, int declaredLen, int actualCount) {
        StringWriter out = new StringWriter();
        ArraySizeSpy spy = new ArraySizeSpy(mapper.createGenerator(out));
        try (spy) {
            mapper.writeValue(spy, value);
        }
        JsonNode actual = mapper.readTree(out.toString());
        assertEquals(mapper.readTree(expectedJson), actual);
        assertEquals(13, spy.starts.size());
        for (Map.Entry<String, JsonNode> property : actual.properties()) {
            String name = property.getKey();
            JsonNode array = property.getValue();
            assertTrue(array.isArray(), name);
            // Bulk writes bypass the delegate's start/end overrides. Count their
            // actual elements from the emitted JSON, independently of the size hint.
            int count = array.size();
            ArrayStart start = spy.starts.get(name);
            assertNotNull(start, name);
            if (start.bulk()) {
                spy.actualCounts.put(name, count);
            }
            assertEquals(actualCount, count, name);
            assertEquals(count, spy.actualCounts.get(name), name);
            if (start.declaredLen() != UNKNOWN_SIZE) {
                assertEquals(count, start.declaredLen(), name);
            }
            assertEquals(declaredLen, start.declaredLen(), name);
            assertTrue(start.hasValue(), name);
            boolean expectBulk = (declaredLen != UNKNOWN_SIZE)
                    && (name.equals("ints") || name.equals("longs") || name.equals("doubles"));
            assertEquals(expectBulk, start.bulk(), name);
        }
    }
}

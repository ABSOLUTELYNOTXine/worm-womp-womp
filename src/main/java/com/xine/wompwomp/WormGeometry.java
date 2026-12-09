package com.xine.wompwomp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class WormGeometry {
    private static final String RESOURCE = "/assets/womp_womp/models/entity/bobbit_worm.bbmodel";
    private static final Model MODEL = load();

    private WormGeometry() {
    }

    public static final double BASE_FLAT_FACE_OFFSET_PIXELS = 0.06;
    public static final double EMISSIVE_FACE_OFFSET_PIXELS = 0.18;

    public static Model model() {
        return MODEL;
    }

    public static boolean isEmissiveFace(String boneName, String cubeName, String faceName) {
        if (!"tip".equals(cubeName)
                || !("north".equals(faceName) || "south".equals(faceName))) {
            return false;
        }
        return "feel_1_tip".equals(boneName)
                || "feel_2_tip".equals(boneName)
                || "feel_3_tip".equals(boneName);
    }

    public static boolean shouldRenderTipSideFace(
            String boneName,
            String cubeName,
            String faceName,
            double normalDotCameraForward,
            boolean emissive
    ) {
        boolean glowTipSide = isEmissiveFace(boneName, cubeName, faceName);
        if (emissive && !glowTipSide) {
            return false;
        }
        return !glowTipSide || normalDotCameraForward < -1.0E-4;
    }

    public static void validate() {
        String[] requiredBones = {
                "root", "body", "head", "jaw_l", "jaw_r", "max_l", "max_r",
                "feel_1", "feel_2", "feel_3",
                "feel_1_mid", "feel_1_tip", "feel_2_mid", "feel_2_tip",
                "feel_3_mid", "feel_3_tip", "tail_tip",
                "seg_02", "seg_03", "seg_4", "seg_05", "seg_06", "tail"
        };
        for (String name : requiredBones) {
            if (findBone(name) == null) {
                throw new IllegalStateException("Missing required Blockbench bone: " + name);
            }
        }
        if (countBones(MODEL.root()) != 23 || countCubes(MODEL.root()) != 45) {
            throw new IllegalStateException(
                    "Unexpected Blockbench rig layout: bones=" + countBones(MODEL.root())
                            + ", cubes=" + countCubes(MODEL.root())
            );
        }
        if (MODEL.textureWidth() != 512 || MODEL.textureHeight() != 512) {
            throw new IllegalStateException("Unexpected Blockbench texture dimensions");
        }
        validateRailPivots();
        validateFeelerTip("feel_2", new Vec3(90.0, 67.5, 90.0));
        validateFeelerTip("feel_3", new Vec3(-90.0, 67.5, -90.0));
    }

    private static void validateRailPivots() {
        for (String name : new String[]{"head", "seg_02", "seg_03", "seg_4", "seg_05", "seg_06", "tail"}) {
            Bone bone = findBone(name);
            for (Cube cube : bone.cubes()) {
                if (cube.name().startsWith("rail_") && !near(cube.origin(), bone.origin())) {
                    throw new IllegalStateException("Rail pivot does not match its segment: "
                            + name + "/" + cube.name());
                }
            }
        }
    }

    private static void validateFeelerTip(String name, Vec3 expectedRotation) {
        Bone midBone = findBone(name + "_mid");
        Bone tipBone = findBone(name + "_tip");
        Cube mid = midBone == null ? null : findCube(midBone, "mid");
        Cube tip = tipBone == null ? null : findCube(tipBone, "tip");
        if (mid == null || tip == null) {
            throw new IllegalStateException("Missing mid or tip cube in " + name);
        }
        if (!near(tip.origin(), new Vec3(26.0, -97.0, 9.0))
                || !near(tip.rotation(), expectedRotation)) {
            throw new IllegalStateException("Unexpected Blockbench tip pivot or rotation in " + name);
        }

        Bounds midBounds = transformedBounds(mid);
        Bounds tipBounds = transformedBounds(tip);
        double overlapY = Math.min(midBounds.maxY(), tipBounds.maxY())
                - Math.max(midBounds.minY(), tipBounds.minY());
        double overlapZ = Math.min(midBounds.maxZ(), tipBounds.maxZ())
                - Math.max(midBounds.minZ(), tipBounds.minZ());
        if (overlapY < 0.25 || overlapZ < 0.25) {
            throw new IllegalStateException("The " + name + " tip no longer follows its mid section");
        }
    }

    private static Cube findCube(Bone bone, String name) {
        for (Cube cube : bone.cubes()) {
            if (cube.name().equals(name)) {
                return cube;
            }
        }
        return null;
    }

    private static boolean near(Vec3 first, Vec3 second) {
        return first.distanceToSqr(second) < 1.0E-6;
    }

    private static Bounds transformedBounds(Cube cube) {
        Quaternionf rotation = new Quaternionf().rotationZYX(
                (float) Math.toRadians(cube.rotation().z),
                (float) Math.toRadians(cube.rotation().y),
                (float) Math.toRadians(cube.rotation().x)
        );
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;

        for (double x : new double[]{cube.from().x, cube.to().x}) {
            for (double y : new double[]{cube.from().y, cube.to().y}) {
                for (double z : new double[]{cube.from().z, cube.to().z}) {
                    Vec3 relative = new Vec3(x, y, z).subtract(cube.origin());
                    Vector3f vector = new Vector3f(
                            (float) relative.x,
                            (float) relative.y,
                            (float) relative.z
                    );
                    rotation.transform(vector);
                    double px = cube.origin().x + vector.x;
                    double py = cube.origin().y + vector.y;
                    double pz = cube.origin().z + vector.z;
                    minX = Math.min(minX, px);
                    minY = Math.min(minY, py);
                    minZ = Math.min(minZ, pz);
                    maxX = Math.max(maxX, px);
                    maxY = Math.max(maxY, py);
                    maxZ = Math.max(maxZ, pz);
                }
            }
        }
        return new Bounds(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private record Bounds(
            double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ
    ) {
    }

    private static int countBones(Bone bone) {
        int count = 1;
        for (Bone child : bone.children()) {
            count += countBones(child);
        }
        return count;
    }

    private static int countCubes(Bone bone) {
        int count = bone.cubes().size();
        for (Bone child : bone.children()) {
            count += countCubes(child);
        }
        return count;
    }

    private static Model load() {
        try (InputStream input = WormGeometry.class.getResourceAsStream(RESOURCE)) {
            if (input == null) {
                throw new IllegalStateException("Missing model resource " + RESOURCE);
            }

            try (InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                JsonObject source = JsonParser.parseReader(reader).getAsJsonObject();
                Map<String, JsonObject> groups = index(source.getAsJsonArray("groups"));
                Map<String, JsonObject> elements = index(source.getAsJsonArray("elements"));
                JsonObject texture = source.getAsJsonArray("textures").get(0).getAsJsonObject();
                int textureWidth = texture.get("width").getAsInt();
                int textureHeight = texture.get("height").getAsInt();
                JsonObject rootNode = source.getAsJsonArray("outliner").get(0).getAsJsonObject();
                Bone root = readBone(rootNode, groups, elements);

                if (root.children().isEmpty()) {
                    throw new IllegalStateException("The Blockbench model has no root children");
                }

                return new Model(root, textureWidth, textureHeight);
            }
        } catch (Exception exception) {
            throw new IllegalStateException("Could not load the Blockbench model", exception);
        }
    }

    private static Bone readBone(
            JsonObject node,
            Map<String, JsonObject> groups,
            Map<String, JsonObject> elements
    ) {
        String uuid = node.get("uuid").getAsString();
        JsonObject source = groups.get(uuid);
        if (source == null) {
            throw new IllegalStateException("Missing Blockbench group " + uuid);
        }

        String name = source.get("name").getAsString();
        Vec3 origin = vector(source.getAsJsonArray("origin"));
        Vec3 rotation = optionalVector(source, "rotation");
        List<Cube> cubes = new ArrayList<>();
        List<Bone> children = new ArrayList<>();

        JsonArray childNodes = node.getAsJsonArray("children");
        for (JsonElement childElement : childNodes) {
            if (childElement.isJsonPrimitive()) {
                String childId = childElement.getAsString();
                JsonObject group = groups.get(childId);
                if (group != null) {
                    JsonObject groupNode = new JsonObject();
                    groupNode.addProperty("uuid", childId);
                    groupNode.add("children", group.getAsJsonArray("children") == null
                            ? new JsonArray() : group.getAsJsonArray("children"));
                    children.add(readBone(groupNode, groups, elements));
                    continue;
                }

                JsonObject element = elements.get(childId);
                if (element != null && "cube".equals(element.get("type").getAsString())) {
                    cubes.add(readCube(element));
                }
                continue;
            }

            JsonObject childNode = childElement.getAsJsonObject();
            String childId = childNode.get("uuid").getAsString();
            if (groups.containsKey(childId)) {
                children.add(readBone(childNode, groups, elements));
            } else {
                JsonObject element = elements.get(childId);
                if (element != null && "cube".equals(element.get("type").getAsString())) {
                    cubes.add(readCube(element));
                }
            }
        }

        return new Bone(name, origin, rotation, List.copyOf(cubes), List.copyOf(children));
    }

    private static Cube readCube(JsonObject source) {
        Map<String, Face> faces = new LinkedHashMap<>();
        JsonObject faceSource = source.getAsJsonObject("faces");
        for (Map.Entry<String, JsonElement> entry : faceSource.entrySet()) {
            JsonObject uv = entry.getValue().getAsJsonObject();
            JsonArray values = uv.getAsJsonArray("uv");
            faces.put(entry.getKey(), new Face(
                    values.get(0).getAsDouble(),
                    values.get(1).getAsDouble(),
                    values.get(2).getAsDouble(),
                    values.get(3).getAsDouble()
            ));
        }

        return new Cube(
                source.get("name").getAsString(),
                vector(source.getAsJsonArray("from")),
                vector(source.getAsJsonArray("to")),
                vector(source.getAsJsonArray("origin")),
                optionalVector(source, "rotation"),
                Map.copyOf(faces)
        );
    }

    private static Map<String, JsonObject> index(JsonArray array) {
        Map<String, JsonObject> result = new HashMap<>();
        for (JsonElement element : array) {
            JsonObject object = element.getAsJsonObject();
            result.put(object.get("uuid").getAsString(), object);
        }
        return result;
    }

    private static Vec3 optionalVector(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonArray()
                ? vector(object.getAsJsonArray(key))
                : Vec3.ZERO;
    }

    private static Vec3 vector(JsonArray array) {
        return new Vec3(
                array.get(0).getAsDouble(),
                array.get(1).getAsDouble(),
                array.get(2).getAsDouble()
        );
    }

    public static Bone findBone(String name) {
        return findBone(MODEL.root(), name);
    }

    private static Bone findBone(Bone bone, String name) {
        if (bone.name().equals(name)) {
            return bone;
        }
        for (Bone child : bone.children()) {
            Bone found = findBone(child, name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    public record Model(Bone root, int textureWidth, int textureHeight) {
    }

    public record Bone(
            String name,
            Vec3 origin,
            Vec3 rotation,
            List<Cube> cubes,
            List<Bone> children
    ) {
    }

    public record Cube(
            String name,
            Vec3 from,
            Vec3 to,
            Vec3 origin,
            Vec3 rotation,
            Map<String, Face> faces
    ) {
    }

    public record Face(double u1, double v1, double u2, double v2) {
    }
}

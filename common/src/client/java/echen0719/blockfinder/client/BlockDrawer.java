package echen0719.blockfinder.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;

import java.util.OptionalDouble;
import java.util.Optional;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;

public class BlockDrawer {
    private static Minecraft client = Minecraft.getInstance();

    private static final RenderPipeline seeThroughLines = RenderPipeline.builder(
        RenderPipelines.GLOBALS_SNIPPET).
        withLocation(Identifier.fromNamespaceAndPath("blockfinder", "pipeline/see_through_lines")).
        withVertexShader(Identifier.withDefaultNamespace("core/rendertype_lines")).
        withFragmentShader(Identifier.withDefaultNamespace("core/rendertype_lines")).
        withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH).
        withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).
        withCull(false).withPrimitiveTopology(PrimitiveTopology.LINES).
        withBindGroupLayout(BindGroupLayouts.PROJECTION). // necessary to prevent no bind group error
        withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS).
        withBindGroupLayout(BindGroupLayouts.FOG).
        withBindGroupLayout(BindGroupLayouts.GLOBALS).
        withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false)
    ).build();

    private static final RenderPassLayout renderPassLayout = RenderPassLayout.simple(
        "blockfinder_render_pass", GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT
    );

    public static RenderPipeline getSeeThroughLinesPipeline() {
        return seeThroughLines;
    }

    // caching instead of rebuilding every update
    private static Map<Integer, Integer> indexCountCache = new HashMap<>();
    private static Map<Integer, GpuBuffer> vertexBufferCache = new HashMap<>();

    private static Map<Integer, Integer> tracerIndexCountCache = new HashMap<>();
    private static Map<Integer, GpuBuffer> tracerVertexBufferCache = new HashMap<>();
    private static final RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.LINES);

    public static int getColor(Object[] color) {
        int r = (Integer) color[0];
        int g = (Integer) color[1];
        int b = (Integer) color[2];
        int a = (int) (((Float) color[3]) * 255);

        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static void clear() {
        for (GpuBuffer buffer : vertexBufferCache.values()) {
            buffer.close();
        }
        vertexBufferCache.clear();
        indexCountCache.clear();

        for (GpuBuffer buffer : tracerVertexBufferCache.values()) {
            buffer.close();
        }
        tracerVertexBufferCache.clear();
        tracerIndexCountCache.clear();
    }

    private static void initBuffer(Object[] color) {
        int colorKey = getColor(color);
        if (vertexBufferCache.containsKey(colorKey)) return; // if color is already cached

        float r = ((Integer) color[0]).floatValue() / 255;
        float g = ((Integer) color[1]).floatValue() / 255;
        float b = ((Integer) color[2]).floatValue() / 255;
        float a = (Float) color[3];

        // https://github.com/AdvancedXRay/XRay-Mod/blob/main/common/src/main/java/pro/mikey/xray/core/OutlineRender.java
        ByteBufferBuilder byteBufferBuilder = new ByteBufferBuilder(seeThroughLines.getVertexFormatBinding(0).getVertexSize() * 1024);
        BufferBuilder bufferBuilder = new BufferBuilder(byteBufferBuilder, seeThroughLines.getPrimitiveTopology(), seeThroughLines.getVertexFormatBinding(0));

        Matrix4f matrix = new Matrix4f(); 

        float offset = 0.002f;
        float x1 = 0 - offset;
        float x2 = 1 + offset;

        float y1 = 0 - offset;
        float y2 = 1 + offset;

        float z1 = 0 - offset;
        float z2 = 1 + offset;

        float lineWidth = 2.0f;

        // cuz ya know, a cube is 12 edges and 6 faces...3rd grade stuff
        drawEdge(bufferBuilder, matrix, x1, y1, z1, x2, y1, z1, r, g, b, a, lineWidth); // Bottom-North
        drawEdge(bufferBuilder, matrix, x1, y1, z2, x2, y1, z2, r, g, b, a, lineWidth); // Bottom-South
        drawEdge(bufferBuilder, matrix, x1, y1, z1, x1, y1, z2, r, g, b, a, lineWidth); // Bottom-West
        drawEdge(bufferBuilder, matrix, x2, y1, z1, x2, y1, z2, r, g, b, a, lineWidth); // Bottom-East

        drawEdge(bufferBuilder, matrix, x1, y2, z1, x2, y2, z1, r, g, b, a, lineWidth); // Top-North
        drawEdge(bufferBuilder, matrix, x1, y2, z2, x2, y2, z2, r, g, b, a, lineWidth); // Top-South
        drawEdge(bufferBuilder, matrix, x1, y2, z1, x1, y2, z2, r, g, b, a, lineWidth); // Top-West
        drawEdge(bufferBuilder, matrix, x2, y2, z1, x2, y2, z2, r, g, b, a, lineWidth); // Top-East

        drawEdge(bufferBuilder, matrix, x1, y1, z1, x1, y2, z1, r, g, b, a, lineWidth); // Side-North
        drawEdge(bufferBuilder, matrix, x2, y1, z1, x2, y2, z1, r, g, b, a, lineWidth); // Side-East
        drawEdge(bufferBuilder, matrix, x1, y1, z2, x1, y2, z2, r, g, b, a, lineWidth); // Side-West
        drawEdge(bufferBuilder, matrix, x2, y1, z2, x2, y2, z2, r, g, b, a, lineWidth); // Side-East

        try (MeshData meshData = bufferBuilder.buildOrThrow()) {
            int indexCount = meshData.drawState().indexCount();
            GpuBuffer vertexBuffer = RenderSystem.getDevice().createBuffer(() -> 
                "blockfinder_buffer " + colorKey, GpuBuffer.USAGE_VERTEX, meshData.vertexBuffer()
            );

            vertexBufferCache.put(colorKey, vertexBuffer);
            indexCountCache.put(colorKey, indexCount);
        }

        ByteBufferBuilder tracerByteBufferBuilder = new ByteBufferBuilder(seeThroughLines.getVertexFormatBinding(0).getVertexSize() * 1024);
        BufferBuilder tracerBufferBuilder = new BufferBuilder(tracerByteBufferBuilder, seeThroughLines.getPrimitiveTopology(), seeThroughLines.getVertexFormatBinding(0));
        
        Matrix4f tracerMatrix = new Matrix4f();
        drawEdge(tracerBufferBuilder, tracerMatrix, 0, 0, 0, 1, 1, 1, r, g, b, a, lineWidth);

        try (MeshData tracerMeshData = tracerBufferBuilder.buildOrThrow()) {
            int tracerIndexCount = tracerMeshData.drawState().indexCount();
            GpuBuffer tracerVertexBuffer = RenderSystem.getDevice().createBuffer(() -> 
                "blockfinder_tracer_buffer " + colorKey, GpuBuffer.USAGE_VERTEX, tracerMeshData.vertexBuffer()
            );

            tracerVertexBufferCache.put(colorKey, tracerVertexBuffer);
            tracerIndexCountCache.put(colorKey, tracerIndexCount);
        }
    }

    public static void drawOutline(PoseStack matrices, List<BlockPos> positions, Object[] color) {
        var colorTextureView = client.gameRenderer.mainRenderTarget().getColorTextureView();
        var depthTextureView = client.gameRenderer.mainRenderTarget().getDepthTextureView();

        try (RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() ->
        "blockfinder_outline", renderPassLayout, colorTextureView, Optional.empty(), depthTextureView, OptionalDouble.empty())) {
            drawOutline(matrices, renderPass, positions, color);
        }
        catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void drawOutline(PoseStack matrices, RenderPass renderPass, List<BlockPos> positions, Object[] color) {
        if (client.level == null || positions == null || positions.isEmpty()) return;
        
        int colorKey = getColor(color);
        if (!vertexBufferCache.containsKey(colorKey)) {
            initBuffer(color);
        }

        GpuBuffer vertexBuffer = vertexBufferCache.get(colorKey);
        int indexCount = indexCountCache.get(colorKey);

        Vec3 cameraPosition = client.gameRenderer.mainCamera().position();
        Matrix4fStack modelViewStack = RenderSystem.getModelViewStack();

        RenderSystem.bindDefaultUniforms(renderPass);

            renderPass.setVertexBuffer(0, vertexBuffer.slice());
            renderPass.setIndexBuffer(indices.getBuffer(indexCount), indices.type());
            renderPass.setPipeline(RenderSystem.getCompiledPipeline(seeThroughLines, renderPassLayout.subpass(0)));

            for (BlockPos position : positions) {
                modelViewStack.pushMatrix();
                modelViewStack.translate(
                    (float)(position.getX() - cameraPosition.x), 
                    (float)(position.getY() - cameraPosition.y), 
                    (float)(position.getZ() - cameraPosition.z)
                );
                
                Matrix4f matrix = new Matrix4f(modelViewStack); // don't know what this does
                modelViewStack.popMatrix();

                GpuBufferSlice[] gpubufferslice = RenderSystem.getDynamicUniforms().writeTransforms(
                    new DynamicGpuData.Transform(
                        matrix,
                        new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), 
                        new Vector3f(), 
                        new Matrix4f()
                    )
                );

                renderPass.setUniform("DynamicTransforms", gpubufferslice[0]);
                renderPass.drawIndexed(indexCount, 1, 0, 0, 0);
            }
    }

    public static void drawTracerLines(PoseStack matrices, List<BlockPos> positions, Object[] color) {
        var colorTextureView = client.gameRenderer.mainRenderTarget().getColorTextureView();
        var depthTextureView = client.gameRenderer.mainRenderTarget().getDepthTextureView();

        try (RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() ->
        "blockfinder_tracers", renderPassLayout, colorTextureView, Optional.empty(), depthTextureView, OptionalDouble.empty())) {
            drawTracerLines(matrices, renderPass, positions, color);
        }
        catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void drawTracerLines(PoseStack matrices, RenderPass renderPass, List<BlockPos> positions, Object[] color) {
        if (client.level == null || positions == null || positions.isEmpty()) return;
        
        int colorKey = getColor(color);
        if (!tracerVertexBufferCache.containsKey(colorKey)) {
            initBuffer(color);
        }

        GpuBuffer tracerVertexBuffer = tracerVertexBufferCache.get(colorKey);
        int tracerIndexCount = tracerIndexCountCache.get(colorKey);

        Vec3 cameraPosition = client.gameRenderer.mainCamera().position();
        Vec3 cameraAngles = client.player.getLookAngle(); // look angle is for camera, head angle is for 3D stuff
        Vec3 startPosition = cameraPosition.add(cameraAngles.scale(0.25)); // slightly in front

        Matrix4fStack modelViewStack = RenderSystem.getModelViewStack();

        RenderSystem.bindDefaultUniforms(renderPass);
            
            renderPass.setVertexBuffer(0, tracerVertexBuffer.slice());
            renderPass.setIndexBuffer(indices.getBuffer(tracerIndexCount), indices.type());
            renderPass.setPipeline(RenderSystem.getCompiledPipeline(seeThroughLines, renderPassLayout.subpass(0)));
            
            for (BlockPos position : positions) {
                Vec3 targetPosition = Vec3.atCenterOf(position); // get center of block

                float dx = (float)(targetPosition.x - startPosition.x);
                float dy = (float)(targetPosition.y - startPosition.y);
                float dz = (float)(targetPosition.z - startPosition.z);

                modelViewStack.pushMatrix();

                modelViewStack.translate(
                    (float)(startPosition.x - cameraPosition.x),
                    (float)(startPosition.y - cameraPosition.y),
                    (float)(startPosition.z - cameraPosition.z)
                );
                modelViewStack.scale(dx, dy, dz); // create unit line and stretch it to camera

                Matrix4f matrix = new Matrix4f(modelViewStack);
                modelViewStack.popMatrix();
                
                GpuBufferSlice[] gpubufferslice = RenderSystem.getDynamicUniforms().writeTransforms(
                    new DynamicGpuData.Transform(
                        matrix,
                        new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), 
                        new Vector3f(), 
                        new Matrix4f()
                    )
                );
                renderPass.setUniform("DynamicTransforms", gpubufferslice[0]);
                renderPass.drawIndexed(tracerIndexCount, 1, 0, 0, 0);
            }
    }


    // ---- Entities (added: unofficial extension) ----

    public static void drawEntityOutlines(List<Entity> entities, Object[] color) {
        var colorTextureView = client.gameRenderer.mainRenderTarget().getColorTextureView();
        var depthTextureView = client.gameRenderer.mainRenderTarget().getDepthTextureView();

        try (RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() ->
        "blockfinder_entity_outline", renderPassLayout, colorTextureView, Optional.empty(), depthTextureView, OptionalDouble.empty())) {
            drawEntityOutlines(renderPass, entities, color);
        }
        catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void drawEntityOutlines(RenderPass renderPass, List<Entity> entities, Object[] color) {
        if (client.level == null || entities == null || entities.isEmpty()) return;

        int colorKey = getColor(color);
        if (!vertexBufferCache.containsKey(colorKey)) {
            initBuffer(color);
        }

        GpuBuffer vertexBuffer = vertexBufferCache.get(colorKey);
        int indexCount = indexCountCache.get(colorKey);

        Vec3 cameraPosition = client.gameRenderer.mainCamera().position();
        Matrix4fStack modelViewStack = RenderSystem.getModelViewStack();

        RenderSystem.bindDefaultUniforms(renderPass);

        renderPass.setVertexBuffer(0, vertexBuffer.slice());
        renderPass.setIndexBuffer(indices.getBuffer(indexCount), indices.type());
        renderPass.setPipeline(RenderSystem.getCompiledPipeline(seeThroughLines, renderPassLayout.subpass(0)));

        for (Entity entity : entities) {
            if (entity == client.player) continue;
            AABB box = entity.getBoundingBox();

            modelViewStack.pushMatrix();
            modelViewStack.translate(
                (float)(box.minX - cameraPosition.x),
                (float)(box.minY - cameraPosition.y),
                (float)(box.minZ - cameraPosition.z)
            );
            modelViewStack.scale(
                (float)(box.maxX - box.minX),
                (float)(box.maxY - box.minY),
                (float)(box.maxZ - box.minZ)
            ); // the cached outline is a unit cube, so stretch it to the hitbox

            Matrix4f matrix = new Matrix4f(modelViewStack);
            modelViewStack.popMatrix();

            GpuBufferSlice[] gpubufferslice = RenderSystem.getDynamicUniforms().writeTransforms(
                new DynamicGpuData.Transform(
                    matrix,
                    new Vector4f(1.0F, 1.0F, 1.0F, 1.0F),
                    new Vector3f(),
                    new Matrix4f()
                )
            );

            renderPass.setUniform("DynamicTransforms", gpubufferslice[0]);
            renderPass.drawIndexed(indexCount, 1, 0, 0, 0);
        }
    }

    public static void drawEntityTracers(List<Entity> entities, Object[] color) {
        var colorTextureView = client.gameRenderer.mainRenderTarget().getColorTextureView();
        var depthTextureView = client.gameRenderer.mainRenderTarget().getDepthTextureView();

        try (RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() ->
        "blockfinder_entity_tracers", renderPassLayout, colorTextureView, Optional.empty(), depthTextureView, OptionalDouble.empty())) {
            drawEntityTracers(renderPass, entities, color);
        }
        catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void drawEntityTracers(RenderPass renderPass, List<Entity> entities, Object[] color) {
        if (client.level == null || client.player == null || entities == null || entities.isEmpty()) return;

        int colorKey = getColor(color);
        if (!tracerVertexBufferCache.containsKey(colorKey)) {
            initBuffer(color);
        }

        GpuBuffer tracerVertexBuffer = tracerVertexBufferCache.get(colorKey);
        int tracerIndexCount = tracerIndexCountCache.get(colorKey);

        Vec3 cameraPosition = client.gameRenderer.mainCamera().position();
        Vec3 cameraAngles = client.player.getLookAngle();
        Vec3 startPosition = cameraPosition.add(cameraAngles.scale(0.25)); // slightly in front

        Matrix4fStack modelViewStack = RenderSystem.getModelViewStack();

        RenderSystem.bindDefaultUniforms(renderPass);

        renderPass.setVertexBuffer(0, tracerVertexBuffer.slice());
        renderPass.setIndexBuffer(indices.getBuffer(tracerIndexCount), indices.type());
        renderPass.setPipeline(RenderSystem.getCompiledPipeline(seeThroughLines, renderPassLayout.subpass(0)));

        for (Entity entity : entities) {
            if (entity == client.player) continue;
            Vec3 targetPosition = entity.getBoundingBox().getCenter();

            float dx = (float)(targetPosition.x - startPosition.x);
            float dy = (float)(targetPosition.y - startPosition.y);
            float dz = (float)(targetPosition.z - startPosition.z);

            modelViewStack.pushMatrix();
            modelViewStack.translate(
                (float)(startPosition.x - cameraPosition.x),
                (float)(startPosition.y - cameraPosition.y),
                (float)(startPosition.z - cameraPosition.z)
            );
            modelViewStack.scale(dx, dy, dz);

            Matrix4f matrix = new Matrix4f(modelViewStack);
            modelViewStack.popMatrix();

            GpuBufferSlice[] gpubufferslice = RenderSystem.getDynamicUniforms().writeTransforms(
                new DynamicGpuData.Transform(
                    matrix,
                    new Vector4f(1.0F, 1.0F, 1.0F, 1.0F),
                    new Vector3f(),
                    new Matrix4f()
                )
            );
            renderPass.setUniform("DynamicTransforms", gpubufferslice[0]);
            renderPass.drawIndexed(tracerIndexCount, 1, 0, 0, 0);
        }
    }

    private static void drawEdge(BufferBuilder buffer, Matrix4f matrix, 
    float x1, float y1, float z1, float x2, float y2, float z2,
    float r, float g, float b, float a, float lineWidth) {
        
        float nx = x2 - x1;
        float ny = y2 - y1;
        float nz = z2 - z1;

        // start & end
        buffer.addVertex(x1, y1, z1).setColor(r, g, b, a).setNormal(nx, ny, nz).setLineWidth(lineWidth);
        buffer.addVertex(x2, y2, z2).setColor(r, g, b, a).setNormal(nx, ny, nz).setLineWidth(lineWidth);
    }
}
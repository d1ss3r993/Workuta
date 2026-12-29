package dev.workutadlc.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Dimon Wolf's PSX watch, converted for the depth-writing accessory pass. See models/wrist/credits.txt. */
final class AppleWatchMesh {
    private static final String RESOURCE = "/assets/workutadlc/models/wrist/apple.wrist";
    private static final Vertex[] CASE;
    private static final Vertex[] BAND;

    static {
        // Two triangle lists. XYZ in hundredths of a millimetre, followed by baked RGB.
        try (var stream = AppleWatchMesh.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) throw new IOException("Missing " + RESOURCE);
            var input = new DataInputStream(stream);
            int housing = input.readUnsignedShort();
            int strap = input.readUnsignedShort();
            CASE = load(input, housing);
            BAND = load(input, strap);
            if (input.read() != -1) throw new IOException("Unexpected wrist mesh data");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private record Vertex(float x, float y, float z, float side, float padding, int color) {
        void emit(PoseStack.Pose pose, VertexConsumer out, float size, float halfWidth) {
            out.addVertex(pose, x*size, y*size + side*halfWidth + padding, z).setColor(color);
        }
    }

    private static Vertex[] load(DataInputStream input, int count) throws IOException {
        if (count == 0 || count % 3 != 0) throw new IOException("Invalid watch vertex count");
        var vertices = new Vertex[count];
        for (int i=0; i<count; i++) {
            float x = input.readShort() * .000046f;
            float depth = input.readShort() * .000039f;
            float along = input.readShort() * .01f;
            int color = 0xff000000 | input.readUnsignedByte()<<16 | input.readUnsignedByte()<<8 | input.readUnsignedByte();
            vertices[i] = fit(x, depth, along, color);
        }
        return vertices;
    }

    // The exported strap is flat. It was split at the two bends before baking.
    // Interpolate the lugs with the case scale, and only the outer edges with the skin width.
    private static Vertex fit(float x, float depth, float along, int color) {
        float d = Math.abs(along), sign = Math.signum(along);
        float top = .095f + depth;
        if (d < 21.2f) return new Vertex(x, along*.0041f, top, 0, 0, color);
        if (d < 26) {
            float t = (d-21.2f)/4.8f;
            return new Vertex(x, sign*.08692f*(1-t), top, sign*t, sign*t*(depth-.015f), color);
        }
        float radius = depth + .003f;
        if (d <= 30) {
            double angle = (d-26)*Math.PI/8;
            return new Vertex(x,0,.092f+radius*(float)Math.cos(angle),sign,
                    sign*(radius*(float)Math.sin(angle)-.015f),color);
        }
        if (d < 74) {
            return new Vertex(x,0,.092f-(d-30)*(.184f/44),sign,sign*(depth-.012f),color);
        }
        if (d < 78) {
            double angle = (d-74)*Math.PI/8;
            return new Vertex(x,0,-.092f-radius*(float)Math.sin(angle),sign,
                    sign*(radius*(float)Math.cos(angle)-.015f),color);
        }
        float weight = sign*(100-d)/22;
        return new Vertex(x,0,-top,weight,-.015f*weight,color);
    }

    static void draw(PoseStack.Pose pose, VertexConsumer out, float size, float width, boolean stockBand) {
        float halfWidth = Math.max(.095f*size,width*.5f+.007f);
        emit(CASE,pose,out,size,halfWidth);
        if (stockBand) emit(BAND,pose,out,size,halfWidth);
    }

    private static void emit(Vertex[] mesh, PoseStack.Pose pose, VertexConsumer out, float size, float halfWidth) {
        for (int i=0; i<mesh.length; i+=3) {
            mesh[i].emit(pose,out,size,halfWidth);
            mesh[i+1].emit(pose,out,size,halfWidth);
            mesh[i+2].emit(pose,out,size,halfWidth);
            // The shared accessory pipeline consumes quads.
            mesh[i+2].emit(pose,out,size,halfWidth);
        }
    }

    private AppleWatchMesh() {}
}

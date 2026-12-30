package dev.galeveil.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import org.joml.Matrix4f;

import java.util.ArrayList;
import static java.lang.Math.*;

/** Small immutable, indexed parametric surfaces. Compiled once, shared by all spirits. */
final class Mesh {
    static final double TAU = PI*2;
    static int mix(int a, int b, double v) {
        v = min(1, max(0, v));
        int r = (int) ((a>>16&255)*(1-v) + (b>>16&255)*v+.5);
        int g = (int) ((a>>8&255)*(1-v) + (b>>8&255)*v+.5);
        int bl = (int) ((a&255)*(1-v) + (b&255)*v+.5);
        return (r<<16)|(g<<8)|bl;
    }
    static double smooth(double a, double b, double x) {
        double t = max(0,min(1,(x-a)/(b-a)));
        return t*t*(3-2*t);
    }
    record Pt(float x, float y, float z, int color) {
        Pt(double x, double y, double z, int color) { this((float)x,(float)y,(float)z,color); }
    }
    interface Surface { Pt at(double u, double v); }
    interface Paint { int color(double x, double y, double z); }

    private final Pt[] points;
    private final int[] indices;
    private Mesh(Pt[] points, int[] indices) { this.points=points; this.indices=indices; }
    static final class Builder {
        private final ArrayList<Pt> vertices=new ArrayList<>();
        // Keep construction off the boxed-Integer path when a new LOD first becomes visible.
        private final IntArrayList faces=new IntArrayList();
        final double detail;
        Builder(double detail){this.detail=detail;}
        int steps(int n) { return max(3,(int)round(n*detail)); }
        void grid(int cols, int rows, Surface s) {
            int start=vertices.size();
            vertices.ensureCapacity(start+(cols+1)*(rows+1));
            if(start==0)faces.ensureCapacity(cols*rows*4);
            for(int j=0; j<=rows; j++) {
                for(int i=0; i<=cols; i++) {
                    vertices.add(s.at((double)i/cols,(double)j/rows));
                    if(i==cols||j==rows) continue;
                    int q=start+j*(cols+1)+i;
                    faces.add(q);faces.add(q+1);faces.add(q+2+cols);faces.add(q+1+cols);
                }
            }
        }
        void ball(double cx,double cy,double cz,double rx,double ry,double rz,int n,int shadow,int lit) {
            ball(cx,cy,cz,rx,ry,rz,n,(x,y,z)->mix(shadow,lit,.45+.54*y+.09*z-.08*x));
        }
        void ball(double cx,double cy,double cz,double rx,double ry,double rz,int n,Paint paint) {
            grid(max(6,steps(n)),max(4,steps(n/2)),(u,v)->{
                double a=u*TAU,b=(v-.5)*PI, c=cos(b);
                double x=c*sin(a), y=sin(b), z=c*cos(a);
                return new Pt(cx+x*rx,cy+y*ry,cz+z*rz,paint.color(x,y,z));
            });
        }
        /** Rounded beveled tube with a per-point tangent and a continuous cross section. */
        void line(int n, double radius, java.util.function.DoubleFunction<Pt> path) {
            grid(max(4,steps(7)),steps(n),(u,t)->{
                Pt p=path.apply(t), lo=path.apply(max(0,t-.001)),hi=path.apply(min(1,t+.001));
                double dx=hi.x-lo.x,dy=hi.y-lo.y,dz=hi.z-lo.z;
                double length=max(1e-9,sqrt(dx*dx+dy*dy+dz*dz));dx/=length;dy/=length;dz/=length;
                double ax=-dy,ay=dx,az=0;
                if(abs(dz)>.99) { ax=dz;ay=0;az=-dx; }
                length=max(1e-9,sqrt(ax*ax+ay*ay+az*az));ax/=length;ay/=length;az/=length;
                double r=radius*(.34+.66*pow(max(0,sin(PI*t)),.33)),c=cos(TAU*u),s=sin(TAU*u);
                return new Pt(p.x+r*(c*ax+s*(dy*az-dz*ay)),
                        p.y+r*(c*ay+s*(dz*ax-dx*az)),p.z+r*(c*az+s*(dx*ay-dy*ax)),p.color);
            });
        }
        Mesh bake(){return new Mesh(vertices.toArray(Pt[]::new),faces.toIntArray());}
    }
    /** The gradients are hand painted in local space; world light still follows the entity. */
    void draw(PoseStack ps, VertexConsumer out, int light, int overlay, float alpha) {
        Matrix4f m=ps.last().pose();
        for(int i:indices) {
            Pt p=points[i];
            float x=p.x,y=p.y,z=p.z;
            out.vertex(m.m00()*x+m.m10()*y+m.m20()*z+m.m30(),
                    m.m01()*x+m.m11()*y+m.m21()*z+m.m31(),
                    m.m02()*x+m.m12()*y+m.m22()*z+m.m32(),
                    ((p.color>>16)&255)/255f,((p.color>>8)&255)/255f,(p.color&255)/255f,alpha,
                    .5f,.5f,overlay,light,0f,1f,0f);
        }
    }
}

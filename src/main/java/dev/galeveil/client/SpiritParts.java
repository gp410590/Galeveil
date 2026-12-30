package dev.galeveil.client;

import static dev.galeveil.client.Mesh.*;
import static java.lang.Math.*;

/** The original Galeveil design. Coordinates are blocks, +Z looks at the viewer. */
final class SpiritParts {
    final Mesh body, eye, closed, wing, palm, tassel, chime, sprout, spark, smile, warning;
    final int dark, sea, bright, frost, flash;
    static final int INK=0x12243c, HONEY=0xffb441, BRASS=0x9c3f22, GILT=0xffffae, PEARL=0xfff9e4;
    final double d;

    SpiritParts(boolean charged,double detail) {
        d=detail;
        dark=charged?0x301a67:0x083859;
        sea=charged?0x7750e3:0x009c9e;
        bright=charged?0xda92ff:0x45edc1;
        frost=charged?0xffebff:0xc5fff3;
        flash=charged?0xffda48:0x7effeb;
        body=body();
        smile=expression(false);
        warning=expression(true);
        eye=eye(false);
        closed=eye(true);
        wing=wing();
        palm=palm();
        tassel=tassel();
        chime=chime();
        sprout=sprout();
        Builder b=new Builder(d);
        star(b,0,0,0,1,1,0xfff8a3,0xffffff);
        spark=b.bake();
    }
    private static void star(Builder b,double x,double y,double z,double w,double h,int edge,int core) {
        b.grid(16,2,(u,v)->{
            double a=u*TAU,r=(1-v)*(.33+.67*pow(abs(cos(2*a)),4));
            return new Pt(x+w*r*sin(a),y+h*r*cos(a),z+v*w*.22,mix(edge,core,v));
        });
    }
    private static double depth(double x,double y) {
        return .437*sqrt(max(.01,1-pow(x/.47,2)-pow(y/.452,2)));
    }
    private Mesh expression(boolean alert) {
        Builder b=new Builder(d);
        if(alert){
            b.ball(0,-.068,.438,.036,.049,.013,16,0x94495c,0x2a1b39);
            b.ball(0,-.087,.447,.024,.016,.006,12,0xeb6e72,0xffac98);
        }
        for(int side:new int[]{-1,1}){
            if(!alert)b.line(9,.009,t->{
                double x=side*.063*t,y=-.055-.021*sin(t*PI)+.007*t;
                return new Pt(x,y,depth(x,y)+.003,0x572f40);
            });
            b.line(10,alert?.016:.012,t->{
                double x=side*(.116+.094*t),y=alert?.135+.068*t-.009*sin(PI*t):.184+.008*sin(t*PI)-t*.013;
                return new Pt(x,y,depth(x,y)+.005,mix(dark,sea,alert?.06:.43));
            });
        }
        return b.bake();
    }
    private Mesh body(){
        Builder b=new Builder(d);
        // Align two vertex rings to the heart-shaped patch rather than sampling
        // a hard colour threshold across arbitrary latitude/longitude edges.
        int cols=max(32,b.steps(84)), faceRows=max(6,b.steps(13)), backRows=max(9,b.steps(22));
        double[] seam=new double[cols+1];
        for(int i=0;i<=cols;i++) {
            double phi=TAU*i/cols, min=0,max=PI/2;
            for(int k=0;k<20;k++) {
                double theta=(min+max)/2,x=sin(theta)*sin(phi),y=sin(theta)*cos(phi);
                double patch=cos(theta)-.46-.52*pow(y+.16,2)-.25*exp(-x*x*32)*smooth(0,.44,y);
                if(patch>0) min=theta; else max=theta;
            }
            seam[i]=(min+max)*.5;
        }
        int rows=faceRows+1+backRows;
        b.grid(cols,rows,(u,v)->{
            double phi=u*TAU,edge=seam[(int)round(u*cols)];
            int j=(int)round(v*rows);
            double theta=j<=faceRows?(edge-.012)*j/faceRows:
                    edge+.012+(PI-edge-.012)*(j-faceRows-1)/backRows;
            double x=sin(theta)*sin(phi),y=sin(theta)*cos(phi),z=cos(theta);
            double light=.47+.43*y-.14*x+.095*z;
            int cap=mix(mix(dark,sea,light*1.7),bright,smooth(.46,.9,light));
            cap=mix(cap,frost,.81*smooth(.84,.97,light));
            int face=mix(mix(sea,0xf4eae5,.59),0xfff6df,smooth(-.8,.02,y));
            face=mix(face,0xfffff8,.84*smooth(-.19,.49,y));
            face=mix(face,mix(sea,0xf8f9fe,.62),.33*smooth(.64,1,theta/edge));
            return new Pt(.47*x,.452*y,.437*z,j<=faceRows?face:cap);
        });
        for(int side:new int[]{-1,1}){
            b.grid(max(8,b.steps(22)),4,(u,v)->{
                double x=side*(.258+.058*cos(u*TAU)*v),y=-.059+.026*sin(u*TAU)*v;
                return new Pt(x,y,depth(x,y)+.003,mix(0xff8c86,0xffdebc,v*v));
            });
            if(d>.5) for(int k=-1;k<=1;k++){
                double cx=.261+k*.021;
                b.line(4,.003,t->{
                    double x=side*(cx+.008*(t-.5)),y=-.066+.015*t;
                    return new Pt(x,y,depth(x,y)+.007,0xe97875);
                });
            }
            // A sweep of enamelling over each temple, also visible from behind.
            b.line(24,.016,t->{
                double a=side*(.18+t*2.72), y=.275+.045*sin(t*TAU+.35);
                double r=sqrt(1-pow(y/.452,2));
                return new Pt(.474*r*sin(a),y,.441*r*cos(a),mix(HONEY,GILT,.5+.5*sin(t*PI*4)));
            });
            if(d>.4)for (int j=0; j<3; j++) {
                double a=side*(1.75+j*.23),y=.03+.055*j;
                double r=sqrt(1-pow(y/.452,2)),sz=.037-.006*j;
                b.ball(.47*r*sin(a),y,.437*r*cos(a),sz,sz,sz,10,sea,frost);
            }
        }
        // A double inlaid star crowning the central seam.
        if(d>.4)star(b,0,.296,.356,.097,.119,BRASS,GILT);
        star(b,0,.299,.361,.088,.11,HONEY,GILT);
        b.ball(0,.301,.388,.032,.046,.024,16,dark,flash);
        if(d>.4)b.ball(-.008,.315,.409,.009,.011,.006,9,frost,0xffffff);
        // Scalloped, folded ruff, bordered in two-tone brass.
        b.grid(max(32,b.steps(64)),max(7,b.steps(12)),(u,v)->{
            double a=TAU*u, fold=cos(8*a), r=.339+.069*sin(PI*v)-.092*v+.018*fold;
            double y=-.235-.237*v+.029*fold*v*v+.023*cos(2*a);
            int c=mix(dark,sea,.18+.68*sin(PI*v)+.21*fold);
            c=mix(c,bright,.43*smooth(.2,1,fold));
            if(v>.78&&v<.96)c=mix(HONEY,GILT,(1+fold)/2);
            return new Pt(sin(a)*r,y,cos(a)*r,c);
        });
        b.grid(max(24,b.steps(56)),b.steps(9),(u,v)->{
            double a=TAU*u,r=.367+.044*cos(TAU*v)+.012*cos(8*a);
            return new Pt(r*sin(a),-.267+.064*sin(TAU*v)+.035*cos(2*a+1),r*cos(a),
                    mix(dark,sea,.5+.5*sin(TAU*v)));
        });
        if(d>.4)for(int i=0;i<8;i++) {
            double a=TAU*i/8;
            b.ball(.405*sin(a),-.301+.035*cos(2*a+1),.405*cos(a),.021,.023,.021,8,BRASS,GILT);
        }
        return b.bake();
    }

    private Mesh eye(boolean shut) {
        Builder b=new Builder(d);
        if(shut){
            b.line(10,.014,t-> new Pt(-.076+.152*t,.031-.041*sin(PI*t),.016,INK));
        } else {
            b.ball(0,0,0,.076,.108,.029,22,(x,y,z)->mix(0x10182e,0x402641,smooth(.42,.96,y)));
            b.ball(0,-.006,.008,.064,.09,.026,22,(x,y,z)->{
                int iris=mix(INK,sea,smooth(.32,-.78,y));
                return mix(iris,flash,smooth(-.6,-.98,y));
            });
            b.ball(0,.014,.022,.041,.066,.016,16,0x112c48,0x0d142f);
            b.ball(-.022,.05,.039,.022,.026,.009,12,0xfffee4,0xffffff);
            if(d>.4)b.ball(.031,-.039,.037,.009,.01,.006,8,frost,0xffffff);
            if(d>.5)star(b,.026,.013,.042,.012,.016,0xcfffe4,0xffffff);
        }
        return b.bake();
    }
    // Each blade is a cambered, closed section on a curved centreline, not a flat sprite.
    private Mesh wing() {
        Builder b=new Builder(d);
        for(int k=0;k<3;k++) {
            int blade=k;
            b.grid(max(10,b.steps(22)),max(7,b.steps(23)),(u,t)->{
                double a=u*TAU, spread=pow(max(0,sin(PI*t)),.72)*(.78+.52*t);
                double centerX=(.535-blade*.055)*t+.06*sin(t*PI);
                double centerY=(.50-blade*.266)*t-.07*sin(t*PI);
                double width=(.115-blade*.019)*spread;
                double side=sin(a), front=cos(a);
                double x=centerX-width*side*(1.1-blade*.37);
                double y=centerY+width*side;
                double z=-.16*t+.046*front*spread-.08*blade+.04*sin(PI*t);
                int c=mix(dark,sea,smooth(-.09,.61,t));
                c=mix(c,bright,smooth(.19,.82,t));
                c=mix(c,PEARL,smooth(.68,1,t));
                c=mix(c,frost,.83*smooth(.46,.89,side));
                c=mix(c,dark,.47*smooth(-.39,-.94,side));
                if(blade==0&&abs(side)<.1&&t<.87)c=mix(HONEY,GILT,t);
                if(blade>0)c=mix(c,frost,.6*smooth(.69,.98,t));
                return new Pt(x,y,z,c);
            });
        }
        b.ball(0,0,0,.082,.091,.079,14,BRASS,GILT);
        b.ball(.009,.004,.059,.056,.059,.037,12,sea,frost);
        if(d>.4)b.ball(.019,.019,.083,.019,.018,.012,9,bright,PEARL);
        if(d>.5) for(int i=0;i<3;i++){
            double t=.47+.095*i,spread=pow(sin(PI*t),.72)*(.78+.52*t);
            double x=.535*t+.06*sin(t*PI)+.059*spread;
            double y=.50*t-.07*sin(t*PI)-.054*spread;
            double z=-.16*t+.042*spread+.04*sin(PI*t);
            double radius=.0125-.0025*i;
            b.ball(x,y,z,radius,radius,radius*.62,8,GILT,PEARL);
        }
        return b.bake();
    }
    private Mesh palm(){
        Builder b=new Builder(d);
        b.grid(b.steps(18),b.steps(14),(u,t)->{
            double a=u*TAU,r=.094*pow(max(0,sin(t*PI)),.63)*(.9+.29*t);
            return new Pt(.155*t+.058*sin(PI*t)+r*cos(a),-.235*t+r*.41*cos(a),
                    .115*t+r*sin(a),mix(mix(sea,bright,smooth(.03,.55,t)),PEARL,smooth(.4,.84,t)));
        });
        return b.bake();
    }
    private Mesh chime(){
        Builder b=new Builder(d);
        b.ball(0,0,0,.05,.058,.041,16,BRASS,GILT);
        b.ball(0,-.106,.006,.096,.095,.089,24,(x,y,z)->{
            int gold=mix(BRASS,HONEY,smooth(-1,.12,y));
            gold=mix(gold,GILT,smooth(.06,.58,y));
            return mix(gold,0xffab39,smooth(.58,1,y));
        });
        b.grid(b.steps(24),6,(u,v)->{
            double r=.092+.009*cos(TAU*v);
            return new Pt(r*sin(TAU*u),-.108+.011*sin(TAU*v),.006+r*cos(TAU*u),mix(BRASS,GILT,.54+.46*sin(TAU*v)));
        });
        if(d>.4) {
            b.ball(0,-.143,.089,.014,.016,.008,9,INK,BRASS);
            b.line(6,.004,t->new Pt(0,-.143-.055*t,.007+.09*sqrt(max(0,1-pow(.39+.61*t,2))),BRASS));
        }
        b.ball(0,-.21,.006,.026,.036,.024,12,sea,flash);
        return b.bake();
    }
    private Mesh tassel() {
        Builder b=new Builder(d);
        b.grid(b.steps(14),b.steps(22),(u,t)->{
            double a=TAU*u, w=sin(a),s=sin(t*PI);
            double x=.36*t+.09*s+w*.095*pow(max(.001,s),.47);
            double y=-.54*t+.075*sin(t*TAU+.2)+w*.058*t;
            int c=mix(sea,dark,.62*pow(s,2));c=mix(c,bright,smooth(.51,.93,t));
            if(abs(w)>.87 || (t>.73&&t<.79)) c=mix(HONEY,GILT,t);
            return new Pt(x,y,-.39*t-.15*s+.028*cos(a)*s,c);
        });
        b.ball(.36,-.54,-.39,.036,.058,.032,12,HONEY,GILT);
        return b.bake();
    }
    private Mesh sprout() {
        Builder b=new Builder(d);
        b.line(10,.018,t->new Pt(.024*sin(PI*t),.149*t,-.055*t,mix(dark,sea,t)));
        for(int i=0;i<2;i++) {
            int sign=i==0?1:-1;
            b.grid(b.steps(16),b.steps(17),(u,t)->{
                double w=sin(TAU*u),radius=pow(max(0,sin(t*PI)),.59),s=sign<0?.76:1;
                int col=mix(sea,bright,smooth(-.1,.58,t));
                col=mix(col,GILT,smooth(.55,.95,t));
                if(abs(w)<.11) col=GILT;
                return new Pt(sign*.239*t*s,.142+(.152*t+.045*sin(t*PI)+.069*radius*w)*s,
                        -.055+.036*radius*cos(TAU*u)+sign*t*.09,col);
            });
        }
        b.ball(0,.138,-.05,.036,.035,.034,10,BRASS,GILT);
        return b.bake();
    }
}

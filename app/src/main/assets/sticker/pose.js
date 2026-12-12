// Fit the original sticker texture to a planar projective warp. The only
// readback is the metric centre and two basis vectors, never the camera frame.
var pixels, intrinsics, result;
var template = POSE_REFERENCE;
function score(h) {
    var sum=0, square=0, dot=0;
    for (var j=0; j<12; j++) for (var i=0; i<12; i++) {
        var u=(i-5.5)/12, v=(j-5.5)/12;
        var w=1+h[6]*u+h[7]*v;
        if (w<0.3) return -1;
        var x=h[0]+(h[2]*u+h[4]*v)/w;
        var y=h[1]+(h[3]*u+h[5]*v)/w;
        var ix=Math.floor(x), iy=Math.floor(y);
        if (ix<0 || ix>=191 || iy<0 || iy>=143) return -1;
        var a=pixels[iy*192+ix], b=pixels[iy*192+ix+192];
        var p=a+(pixels[iy*192+ix+1]-a)*(x-ix);
        var q=b+(pixels[iy*192+ix+193]-b)*(x-ix);
        var g=p+(q-p)*(y-iy);
        sum+=g; square+=g*g; dot+=g*template[j*12+i];
    }
    var contrast=Math.sqrt(Math.max(0,square-sum*sum/144));
    return contrast>85 ? dot/contrast : -1;
}
var best=-1, fit=null;
var scales=[12,16,21,28,37,49,65,85];
for (var y=14; y<136; y+=8) for (var x=14; x<184; x+=8) {
    for (var k=0; k<scales.length; k++) for (var r=0; r<16; r++) {
        var angle=r*Math.PI/8, c=Math.cos(angle)*scales[k], s=Math.sin(angle)*scales[k];
        var seed=[x,y,c,s,-s,c,0,0], value=score(seed);
        if (value>best) { best=value; fit=seed; }
    }
}
if (fit && best>0.54) {
    var steps=[3,3,5,5,5,5,.18,.18];
    for (var round=0; round<6; round++) {
        for (var n=0; n<8; n++) {
            var saved=fit[n], strongest=saved;
            for (var sign=-1; sign<=1; sign+=2) {
                fit[n]=saved+sign*steps[n];
                var quality=score(fit);
                if (quality>best) { best=quality; strongest=fit[n]; }
            }
            fit[n]=strongest;
            steps[n]*=.72;
        }
    }
}
result[0]=0;
if (fit && best>.80) {
    var fx=intrinsics[0], fy=intrinsics[4], cx=intrinsics[2], cy=intrinsics[5];
    var h=fit, px=(h[0]-cx)/fx, py=(h[1]-cy)/fy;
    var a=[h[2]/fx+px*h[6],h[3]/fy+py*h[6],h[6]];
    var b=[h[4]/fx+px*h[7],h[5]/fy+py*h[7],h[7]];
    var la=Math.sqrt(a[0]*a[0]+a[1]*a[1]+a[2]*a[2]);
    var lb=Math.sqrt(b[0]*b[0]+b[1]*b[1]+b[2]*b[2]);
    var cosine=(a[0]*b[0]+a[1]*b[1]+a[2]*b[2])/(la*lb);
    var z=.10/(la+lb);
    if (Math.abs(cosine)<.30 && la/lb>.75 && la/lb<1.33 && z>.12 && z<2) {
        result[0]=best;
        result[1]=px*z; result[2]=-py*z; result[3]=-z;
        for (var i=0;i<3;i++) {
            var axisSign=i===0?1:-1;
            result[4+i]=axisSign*a[i]/la;
            result[7+i]=axisSign*b[i]/lb;
        }
    }
}

// Inputs are a 192 by 144 rectified grayscale image and two normalized 12 by 12 references.
// Only the winning class leaves the spatial service. Search the guide's central region.
var pixels, result;
var templates = REFERENCE_VALUES;
var best = [-1,-1];
var sides = [14,18,23,29,36,45,56,70];
for (var cy=56; cy<=88; cy+=4) {
    for (var cx=76; cx<=116; cx+=4) {
        for (var k=0; k<sides.length; k++) {
            for (var rot=0; rot<8; rot++) {
                var angle=rot*Math.PI/4, u=Math.cos(angle)*sides[k]/12, v=Math.sin(angle)*sides[k]/12;
                var sum=0, squares=0, candy=0, nature=0;
                for (var j=0;j<12;j++) {
                    for (var i=0;i<12;i++) {
                        var x=Math.round(cx+(i-5.5)*u-(j-5.5)*v);
                        var y=Math.round(cy+(i-5.5)*v+(j-5.5)*u);
                        var radius=Math.max(1,Math.round(sides[k]/48));
                        var p=(pixels[(y-radius)*192+x-radius]+pixels[(y-radius)*192+x+radius]
                              +pixels[(y+radius)*192+x-radius]+pixels[(y+radius)*192+x+radius])/4;
                        var idx=j*12+i;
                        sum+=p; squares+=p*p;
                        candy+=p*templates[0][idx]; nature+=p*templates[1][idx];
                    }
                }
                var scale=Math.sqrt(Math.max(0,squares-sum*sum/144));
                if (scale>85) {
                    best[0]=Math.max(best[0],candy/scale);
                    best[1]=Math.max(best[1],nature/scale);
                }
            }
        }
    }
}
var winner=best[0]>best[1]?0:1;
result[0]=best[winner]>.74 && best[winner]-best[1-winner]>.055 ? winner+1 : 0;

package gen;

import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import static gen.Exact.*;

class VersionProof {
    static void run() {
        int[] strides={1,2,3,4,7,8,16,32};
        for(int x0:new int[]{0,-1,-29999999,357,29994444,Integer.MIN_VALUE+20,Integer.MAX_VALUE-100}) {
            for(int i:strides) for(int j:strides) {
                var volume=new DensityVolume(5,17,6,x0,-72,-900,i,j,i);
                for(int k=0;k<=6*i;k++) for(int y=-4;y<=j*18;y++) for(int z:new int[]{-1,0,i-1,i*5,i*6,i+1}) {
                    add(volume.indexOfBlock(x0+k,-72+y,-900+z));
                    add(volume.fitsOnGrid(k+1,y+5,z+2)?1:0);
                }
            }
        }
        finish("density-grid");
    }
}

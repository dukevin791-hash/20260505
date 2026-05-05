import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;

public class FinalSegmentation {

    static int w, h;
    static int K = 3;

    public static void main(String[] args) {
        try {

            BufferedImage img = ImageIO.read(
                new File("C:/Users/User/pictee/001.jpg")
            );

            if (img == null) {
                System.out.println("圖片讀取失敗");
                return;
            }

            w = img.getWidth();
            h = img.getHeight();

            int[][] labels = kmeans(img);
            int catLabel = findCenterLabel(labels);
            int[][] comp = largestComponent(labels, catLabel);

            boolean[][] mask = buildMask(comp);

            // ⭐ 填洞
            fillHoles(mask);

            // ⭐ 平滑
            for(int i=0;i<2;i++){
                mask = dilate(mask);
                mask = erode(mask);
            }

            // ⭐ 去除細長物（柵欄）
            mask = removeThinObjects(mask);

            // ⭐ 收縮避免吃背景
            mask = erode(mask);

            int[] avg = avgColor(img, labels, catLabel);

            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);

            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {

                    int rgb = img.getRGB(x, y);
                    int r = (rgb >> 16) & 255;
                    int g = (rgb >> 8) & 255;
                    int b = rgb & 255;

                    float[] hsv = Color.RGBtoHSB(r, g, b, null);
                    float hue = hsv[0] * 360;
                    float sat = hsv[1];

                    double colorDist = Math.sqrt(
                        (r - avg[0]) * (r - avg[0]) +
                        (g - avg[1]) * (g - avg[1]) +
                        (b - avg[2]) * (b - avg[2])
                    );

                    boolean isCat =
                        labels[x][y] == catLabel &&
                        comp[x][y] == 1 &&
                        mask[x][y] &&
                        colorDist < 65 &&
                        hue > 10 && hue < 50 &&
                        sat > 0.25;

                    if (isCat) {
                        out.setRGB(x, y, Color.RED.getRGB());
                    } else {
                        int gray = (r + g + b) / 3;

                        if (gray > 140)
                            out.setRGB(x, y, Color.GREEN.getRGB());
                        else
                            out.setRGB(x, y, Color.BLUE.getRGB());
                    }
                }
            }

            ImageIO.write(out, "jpg",
                new File("C:/Users/User/pictee/final_result.jpg"));

            System.out.println("完成：純Java最終強化版");

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // ===== KMEANS =====
    static int[][] kmeans(BufferedImage img) {
        int[][] labels = new int[w][h];
        int[][] centers = new int[K][3];
        Random rand = new Random();

        for (int k = 0; k < K; k++) {
            centers[k][0] = rand.nextInt(256);
            centers[k][1] = rand.nextInt(256);
            centers[k][2] = rand.nextInt(256);
        }

        for (int iter = 0; iter < 10; iter++) {

            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {

                    int rgb = img.getRGB(x, y);
                    int r = (rgb >> 16) & 255;
                    int g = (rgb >> 8) & 255;
                    int b = rgb & 255;

                    double best = 1e9;
                    int bestK = 0;

                    for (int k = 0; k < K; k++) {
                        double d = Math.pow(r - centers[k][0],2)
                                 + Math.pow(g - centers[k][1],2)
                                 + Math.pow(b - centers[k][2],2);

                        if (d < best) {
                            best = d;
                            bestK = k;
                        }
                    }
                    labels[x][y] = bestK;
                }
            }

            int[][] sum = new int[K][3];
            int[] count = new int[K];

            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {

                    int k = labels[x][y];
                    int rgb = img.getRGB(x, y);

                    sum[k][0] += (rgb >> 16) & 255;
                    sum[k][1] += (rgb >> 8) & 255;
                    sum[k][2] += rgb & 255;
                    count[k]++;
                }
            }

            for (int k = 0; k < K; k++) {
                if (count[k] > 0) {
                    centers[k][0] = sum[k][0] / count[k];
                    centers[k][1] = sum[k][1] / count[k];
                    centers[k][2] = sum[k][2] / count[k];
                }
            }
        }
        return labels;
    }

    static int findCenterLabel(int[][] labels) {
        int[] count = new int[K];
        for (int y = h/3; y < 2*h/3; y++)
            for (int x = w/3; x < 2*w/3; x++)
                count[labels[x][y]]++;

        int best = 0;
        for (int i = 1; i < K; i++)
            if (count[i] > count[best]) best = i;

        return best;
    }

    static int[][] largestComponent(int[][] labels, int target) {
        boolean[][] vis = new boolean[w][h];
        int[][] comp = new int[w][h];

        int maxSize = 0, bestId = 0, id = 1;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {

                if (!vis[x][y] && labels[x][y] == target) {
                    int size = flood(x,y,id,labels,vis,comp,target);

                    if (size > maxSize) {
                        maxSize = size;
                        bestId = id;
                    }
                    id++;
                }
            }
        }

        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                comp[x][y] = (comp[x][y] == bestId) ? 1 : 0;

        return comp;
    }

    static int flood(int sx,int sy,int id,int[][] lab,boolean[][] vis,int[][] comp,int t){
        int count=0;
        Queue<int[]> q=new LinkedList<>();
        q.add(new int[]{sx,sy});
        vis[sx][sy]=true;

        while(!q.isEmpty()){
            int[] p=q.poll();
            int x=p[0],y=p[1];
            comp[x][y]=id;
            count++;

            int[][] d={{1,0},{-1,0},{0,1},{0,-1}};
            for(int[] dir:d){
                int nx=x+dir[0],ny=y+dir[1];
                if(nx>=0&&ny>=0&&nx<w&&ny<h&&!vis[nx][ny]&&lab[nx][ny]==t){
                    vis[nx][ny]=true;
                    q.add(new int[]{nx,ny});
                }
            }
        }
        return count;
    }

    static boolean[][] buildMask(int[][] comp){
        boolean[][] m=new boolean[w][h];
        for(int y=0;y<h;y++)
            for(int x=0;x<w;x++)
                m[x][y]=comp[x][y]==1;
        return m;
    }

    static void fillHoles(boolean[][] mask) {
        boolean[][] visited = new boolean[w][h];
        Queue<int[]> q = new LinkedList<>();

        for (int x = 0; x < w; x++) {
            q.add(new int[]{x,0});
            q.add(new int[]{x,h-1});
        }
        for (int y = 0; y < h; y++) {
            q.add(new int[]{0,y});
            q.add(new int[]{w-1,y});
        }

        while (!q.isEmpty()) {
            int[] p = q.poll();
            int x = p[0], y = p[1];

            if (x<0||y<0||x>=w||y>=h) continue;
            if (visited[x][y] || mask[x][y]) continue;

            visited[x][y] = true;

            q.add(new int[]{x+1,y});
            q.add(new int[]{x-1,y});
            q.add(new int[]{x,y+1});
            q.add(new int[]{x,y-1});
        }

        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                if (!visited[x][y])
                    mask[x][y] = true;
    }

    static boolean[][] dilate(boolean[][] m){
        boolean[][] r=new boolean[w][h];
        for(int y=1;y<h-1;y++)
            for(int x=1;x<w-1;x++)
                for(int j=-1;j<=1;j++)
                    for(int i=-1;i<=1;i++)
                        if(m[x+i][y+j]) r[x][y]=true;
        return r;
    }

    static boolean[][] erode(boolean[][] m){
        boolean[][] r=new boolean[w][h];
        for(int y=1;y<h-1;y++)
            for(int x=1;x<w-1;x++){
                boolean ok=true;
                for(int j=-1;j<=1;j++)
                    for(int i=-1;i<=1;i++)
                        if(!m[x+i][y+j]) ok=false;
                r[x][y]=ok;
            }
        return r;
    }

    static boolean[][] removeThinObjects(boolean[][] mask) {
        boolean[][] out = new boolean[w][h];

        for (int y = 2; y < h-2; y++) {
            for (int x = 2; x < w-2; x++) {

                int count = 0;

                for (int j=-2;j<=2;j++)
                    for (int i=-2;i<=2;i++)
                        if (mask[x+i][y+j]) count++;

                if (count > 12)
                    out[x][y] = true;
            }
        }
        return out;
    }

    static int[] avgColor(BufferedImage img, int[][] labels, int catLabel){
        int sumR=0,sumG=0,sumB=0,count=0;

        for(int y=0;y<h;y++){
            for(int x=0;x<w;x++){
                if(labels[x][y]==catLabel){
                    int rgb=img.getRGB(x,y);
                    sumR+=(rgb>>16)&255;
                    sumG+=(rgb>>8)&255;
                    sumB+=rgb&255;
                    count++;
                }
            }
        }
        return new int[]{sumR/count,sumG/count,sumB/count};
    }
}
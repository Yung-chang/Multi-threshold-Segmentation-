import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Stack;
import javax.imageio.ImageIO;

public class TigerColorSegmentation {

    // 座標點類別
    static class Point {
        int x, y;
        Point(int x, int y) { this.x = x; this.y = y; }
    }

    public static void main(String[] args) {
        try {
            // 1. 讀取圖片 (確保 tiger.jpg 在同一個目錄)
            System.out.println("正在讀取圖片...");
            BufferedImage img = ImageIO.read(new File("tiger.jpg"));
            if (img == null) {
                System.out.println("找不到 tiger.jpg，請確認路徑！");
                return;
            }
            
            int width = img.getWidth();
            int height = img.getHeight();
            
            // 複製一張原圖，準備用來畫上顏色
            BufferedImage outputImg = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    outputImg.setRGB(x, y, img.getRGB(x, y));
                }
            }

            // 2. 顏色門檻值切割 (尋找橘色皮毛 + 白色皮毛)
            System.out.println("正在進行色彩辨識...");
            int[][] binaryMap = new int[width][height];

            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int rgb = img.getRGB(x, y);
                    int r = (rgb >> 16) & 0xFF;
                    int g = (rgb >> 8) & 0xFF;
                    int b = rgb & 0xFF;
                    
                    // 條件 A：橘黃色皮毛
                    boolean isOrange = (r > 100 && r > g * 1.1 && b < 150);
                    // 條件 B：白色皮毛 (RGB都很高且數值相近，用來補足臉頰和下巴)
                    boolean isWhite = (r > 160 && g > 160 && b > 160 && Math.abs(r - g) < 25 && Math.abs(r - b) < 25);
                    
                    if (isOrange || isWhite) {
                        binaryMap[x][y] = 1; // 標記為老虎
                    } else {
                        binaryMap[x][y] = 0; // 草地或陰影
                    }
                }
            }

            // 3. 形態學膨脹 (Dilation) - 填補黑色條紋的空隙
            System.out.println("正在進行膨脹處理...");
            // 【關鍵修改】將膨脹次數降為 4，避免左邊跟右邊的老虎黏在一起變成同一隻
            int dilationIterations = 4; 
            int[][] tempMap = new int[width][height];
            
            for (int i = 0; i < dilationIterations; i++) {
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        if (binaryMap[x][y] == 1) {
                            tempMap[x][y] = 1;
                            // 將 1 往上下左右擴散
                            if (x > 0) tempMap[x - 1][y] = 1;
                            if (x < width - 1) tempMap[x + 1][y] = 1;
                            if (y > 0) tempMap[x][y - 1] = 1;
                            if (y < height - 1) tempMap[x][y + 1] = 1;
                        }
                    }
                }
                // 將長胖後的結果存回 binaryMap
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        binaryMap[x][y] = tempMap[x][y];
                    }
                }
            }

            // 定義要塗上的顏色盤
            Color[] palette = {
                new Color(255, 0, 0),    // Red (第一隻找到的老虎)
                new Color(0, 0, 255),    // Blue (第二隻找到的老虎)
                new Color(0, 255, 0),    // Green
                new Color(255, 255, 0),  // Yellow
                new Color(0, 255, 255),  // Cyan
                new Color(255, 0, 255)   // Magenta
            };

            // 4. 連通分量標記 (Flood Fill 尋找大區塊)
            System.out.println("正在尋找連通區塊並著色...");
            boolean[][] visited = new boolean[width][height];
            int colorIndex = 0;
            int instanceCount = 0;

            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (binaryMap[x][y] == 1 && !visited[x][y]) {
                        
                        // 取得這個區塊「所有」的像素點
                        List<Point> regionPixels = floodFill(binaryMap, visited, x, y, width, height);
                        
                        // 過濾雜訊：面積大於 8000 像素才認為是一隻老虎
                        if (regionPixels.size() > 8000) {
                            Color overlayColor = palette[colorIndex % palette.length];
                            
                            // 幫這塊區域塗上顏色 (半透明效果)
                            for (Point p : regionPixels) {
                                int origRGB = outputImg.getRGB(p.x, p.y);
                                int blendedRGB = blendColor(origRGB, overlayColor, 0.5f); // 50% 透明度
                                outputImg.setRGB(p.x, p.y, blendedRGB);
                            }
                            
                            instanceCount++;
                            System.out.println("找到目標 " + instanceCount + "，面積: " + regionPixels.size() + "，塗上顏色：" + colorIndex);
                            colorIndex++;
                        }
                    }
                }
            }

            // 5. 儲存結果
            ImageIO.write(outputImg, "png", new File("tiger_final_segmented_v2.png"));
            System.out.println("\n處理完成！總共辨識出 " + instanceCount + " 個大區塊。");
            System.out.println("請查看產生的圖片：tiger_final_segmented_v2.png");

        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // --- 輔助函數：油漆桶演算法 ---
    private static List<Point> floodFill(int[][] map, boolean[][] visited, int startX, int startY, int width, int height) {
        List<Point> pixels = new ArrayList<>();
        Stack<Point> stack = new Stack<>();
        stack.push(new Point(startX, startY));

        while (!stack.isEmpty()) {
            Point p = stack.pop();
            int x = p.x; int y = p.y;

            if (x < 0 || x >= width || y < 0 || y >= height) continue;
            if (visited[x][y] || map[x][y] == 0) continue;

            visited[x][y] = true;
            pixels.add(p);

            stack.push(new Point(x + 1, y));
            stack.push(new Point(x - 1, y));
            stack.push(new Point(x, y + 1));
            stack.push(new Point(x, y - 1));
        }
        return pixels;
    }

    // --- 輔助函數：Alpha Blending 半透明混色 ---
    private static int blendColor(int baseRGB, Color overlay, float alpha) {
        int r1 = (baseRGB >> 16) & 0xFF;
        int g1 = (baseRGB >> 8) & 0xFF;
        int b1 = baseRGB & 0xFF;

        int r2 = overlay.getRed();
        int g2 = overlay.getGreen();
        int b2 = overlay.getBlue();

        int r = (int) (r1 * (1 - alpha) + r2 * alpha);
        int g = (int) (g1 * (1 - alpha) + g2 * alpha);
        int b = (int) (b1 * (1 - alpha) + b2 * alpha);

        return (255 << 24) | (r << 16) | (g << 8) | b;
    }
}
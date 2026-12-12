public class Test1 {


    /**
     * 给定两个升序排列的整型数组 a 和 b，返回一个新的升序数组，包含两者的全部元素（保留重复值）。
     * <p>
     * int[] merge(int[] a, int[] b);
     * <p>
     * 要求：
     * <p>
     * 时间复杂度 O(m + n)，不允许调用排序 API
     * <p>
     * <p>
     * int i = a.length
     * int j = b.legnth
     * int[] res = new int[i+j]
     * <p>
     * for (length=a+b) {
     * <p>
     * if (curI == i){
     * <p>
     * res[j] = b[j]
     * <p>
     * <p>
     * } else {
     * a[i] >= a[j] ? curI++ : j++
     * }
     * <p>
     * <p>
     * cur = Math.min(a[i], b[j])
     * res[curIndex] = cur
     * }
     *
     * @param args
     */
    public static void main(String[] args) {
        // int[] merge(int[] a, int[] b);
    }

    int[] merge(int[] a, int[] b) {
        // 给定两个升序排列的整型数组 a 和 b，返回一个新的升序数组，包含两者的全部元素（保留重复值）。
        int aLen = a.length;
        int bLen = b.length;

        int sumLen = aLen + bLen;
        int[] res = new int[sumLen];

        for (int i = 0, j = 0, k = 0; k < sumLen; k++) {
            if (i == aLen) {
                // a 处理完
                res[k] = b[j++];
                continue;
            }

            if (j == bLen) {
                // b 处理完
                res[k] = a[i++];
                continue;
            }


            int curMin = Math.min(a[i], b[j]);
            if (a[i] <= b[j]) {
                i = i + 1;
            } else {
                j = j + 1;
            }

            res[k] = curMin;
        }

        return res;
    }
}

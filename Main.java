import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.IntSupplier;

public class Main {
    static final int N = 500_000;
    static volatile long sink;
    record Offer(int sku, int cents) {}
    record Search(int price, int visited) {}
    static class Node {
        int sku, price;
        Node left, right;
        Node(int sku, int price) { this.sku = sku; this.price = price; }
    }
    static class BST {
        Node root, max;
        int size;
        // Ordinary unbalanced BST insertion, iterative to avoid StackOverflowError.
        void put(int sku, int price) {
            if (root == null) { root = max = new Node(sku, price); size++; return; }
            Node p = root;
            while (true) {
                if (sku == p.sku) { p.price = Math.min(p.price, price); return; }
                if (sku < p.sku) {
                    if (p.left == null) { p.left = new Node(sku, price); size++; return; }
                    p = p.left;
                } else {
                    if (p.right == null) {
                        p.right = new Node(sku, price); size++;
                        if (sku > max.sku) max = p.right;
                        return;
                    }
                    p = p.right;
                }
            }
        }
        // Same insertion position as put(), for nondecreasing input only.
        // Caching the maximum avoids quadratic loading, NOT the linear search.
        void appendSorted(int sku, int price) {
            if (max == null) { put(sku, price); return; }
            if (sku < max.sku) throw new IllegalArgumentException("Input not sorted");
            if (sku == max.sku) { max.price = Math.min(max.price, price); return; }
            max.right = new Node(sku, price); max = max.right; size++;
        }
        int get(int sku) {
            Node p = root;
            while (p != null) {
                if (sku == p.sku) return p.price;
                p = sku < p.sku ? p.left : p.right;
            }
            return -1;
        }
        Search inspect(int sku) {
            int count = 0; Node p = root;
            while (p != null) {
                count++;
                if (sku == p.sku) return new Search(p.price, count);
                p = sku < p.sku ? p.left : p.right;
            }
            return new Search(-1, count);
        }
        int chainLength() {
            int count = 0;
            for (Node p = root; p != null; p = p.right) {
                if (p.left != null) throw new AssertionError("Not a right-only chain");
                count++;
            }
            return count;
        }
    }
    static class CountingComparator implements Comparator<Integer> {
        boolean counting; int count;
        public int compare(Integer a, Integer b) {
            if (counting) count++;
            return Integer.compare(a, b);
        }
        int visits(TreeMap<Integer,Integer> map, int key) {
            count = 0; counting = true; map.get(key); counting = false; return count;
        }
    }
    static List<Offer> load(Path path) throws IOException {
        List<Offer> list = new ArrayList<>();
        try (BufferedReader r = Files.newBufferedReader(path)) {
            if (!"sku,price_cents".equals(r.readLine())) throw new IOException("Wrong header");
            String s;
            while ((s = r.readLine()) != null) {
                String[] a = s.split(",", -1);
                if (a.length != 2) throw new IOException("Invalid row: " + s);
                int sku = Integer.parseInt(a[0]), price = Integer.parseInt(a[1]);
                if (sku <= 0 || price < 0) throw new IOException("Invalid SKU or price");
                list.add(new Offer(sku, price));
            }
        }
        return list;
    }
    static void medianOrder(BST t, List<Offer> data, int lo, int hi) {
        if (lo >= hi) return;
        int m = (lo + hi) >>> 1; Offer o = data.get(m);
        t.put(o.sku(), o.cents());
        medianOrder(t, data, lo, m); medianOrder(t, data, m+1, hi);
    }
    static double medianMicros(IntSupplier lookup, int repeats) {
        for (int i = 0; i < Math.min(repeats, 1000); i++) sink += lookup.getAsInt();
        double[] samples = new double[9];
        for (int j = 0; j < samples.length; j++) {
            long sum = 0, start = System.nanoTime();
            for (int i = 0; i < repeats; i++) sum += lookup.getAsInt();
            long elapsed = System.nanoTime() - start;
            sink = sum;
            samples[j] = elapsed / (1000.0 * repeats);
        }
        Arrays.sort(samples); return samples[4];
    }
    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        Path path = Path.of(args.length == 0 ? "prices_sorted.csv" : args[0]);
        boolean fullNaive = Arrays.asList(args).contains("--full-naive");
        long start = System.nanoTime(); List<Offer> data = load(path);
        if (data.size() != N) throw new IllegalArgumentException("Expected 500000 rows");
        for (int i = 0; i < N; i++) if (data.get(i).sku() != i+1) throw new IllegalArgumentException("Expected SKU 1..500000 sorted");
        System.out.printf("Java %s; loaded %,d rows in %.3f ms%n", System.getProperty("java.version"), data.size(), (System.nanoTime()-start)/1e6);
        System.out.println("Ordinary insertion on sorted prefixes (no shortcut):");
        for (int n : new int[]{1000, 5000, 10000, 20000}) {
            BST t = new BST(); start = System.nanoTime();
            for (int i=0; i<n; i++) { Offer o=data.get(i); t.put(o.sku(),o.cents()); }
            double ms = (System.nanoTime()-start)/1e6;
            if (t.chainLength()!=n || t.inspect(n).visited()!=n) throw new AssertionError();
            System.out.printf("n=%6d height(nodes)=%6d insertion_ms=%10.3f%n", n,n,ms);
        }
        System.out.println("\nWorst-case search of last SKU (median microseconds per lookup):");
        System.out.println("n,bst_visits,bst_us,balanced_bst_visits,balanced_bst_us,treemap_visits,treemap_us");
        for (int n : new int[]{10000,50000,100000,250000,500000}) {
            BST chain = new BST(), balanced = new BST(); CountingComparator cmp = new CountingComparator();
            TreeMap<Integer,Integer> map = new TreeMap<>(cmp);
            for (int i=0; i<n; i++) {
                Offer o=data.get(i);
                if (fullNaive) chain.put(o.sku(),o.cents()); else chain.appendSorted(o.sku(),o.cents());
                map.merge(o.sku(),o.cents(),Math::min);
            }
            medianOrder(balanced,data,0,n);
            if (chain.chainLength()!=n) throw new AssertionError();
            Integer key=n; int expected=data.get(n-1).cents();
            if (chain.get(n)!=expected || balanced.get(n)!=expected || map.get(key)!=expected) throw new AssertionError();
            int c=chain.inspect(n).visited(), b=balanced.inspect(n).visited(), m=cmp.visits(map,n);
            double ct=medianMicros(()->chain.get(n),Math.max(16,8_000_000/n));
            double bt=medianMicros(()->balanced.get(n),100_000);
            double mt=medianMicros(()->map.get(key),100_000);
            System.out.printf("%d,%d,%.3f,%d,%.3f,%d,%.3f%n",n,c,ct,b,bt,m,mt);
            if(n==N) {
                if(chain.inspect(N+1).visited()!=N || chain.get(N+1)!=-1 || map.get(N+1)!=null) throw new AssertionError();
                System.out.printf("Missing SKU %d: BST=%d visits, TreeMap=%d visits%n",N+1,chain.inspect(N+1).visited(),cmp.visits(map,N+1));
                int cheaper=expected/2;
                chain.put(n,cheaper); map.merge(n,cheaper,Math::min);
                chain.put(n,expected+100); map.merge(n,expected+100,Math::min);
                if(chain.get(n)!=cheaper || map.get(n)!=cheaper) throw new AssertionError();
                System.out.printf("Duplicate offers SKU %d: initial=%d, cheaper=%d, expensive=%d, min=%d cents%n",n,expected,cheaper,expected+100,map.get(n));
            }
        }
        System.out.println("All checks passed.");
    }
}

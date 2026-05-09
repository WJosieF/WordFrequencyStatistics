package GUI;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.io.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;

/**
 * 并行词频统计系统 - 支持批量多文件并行处理
 * 并行策略：
 *   第一层（文件级）：线程池，多个文件同时处理
 *   第二层（文件内）：Fork/Join 框架，单个文件内部分治统计
 */
public class ParallelWordCount {

    // UI 组件
    private JFrame frame;
    private JTextArea resultArea;
    private JLabel fileLabel;
    private JLabel timeLabel;
    private JLabel wordCountLabel;
    private JProgressBar progressBar;
    private JButton startBtn;
    private JButton selectBtn;
    private JButton clearBtn;

    // 批量文件列表
    private List<File> selectedFiles = new ArrayList<>();

    // 全局统计结果（线程安全）
    private Map<String, Integer> globalWordCount;

    // 第一层线程池（文件级并行）
    private ExecutorService fileExecutor;

    // Fork/Join 线程池（文件内部分治，复用同一个）
    private final ForkJoinPool forkJoinPool = new ForkJoinPool();

    // 阈值：少于此行数时直接串行处理
    private static final int THRESHOLD = 2000;

    public ParallelWordCount() {
        initUI();
    }

    /**
     * 初始化用户界面
     */
    private void initUI() {
        frame = new JFrame("并行词频统计系统 - 批量并行版");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(950, 700);
        frame.setLocationRelativeTo(null);
        frame.setLayout(new BorderLayout(10, 10));

        // ========== 顶部面板 ==========
        JPanel topPanel = new JPanel(new BorderLayout(10, 5));
        topPanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        // 文件选择区域
        JPanel filePanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        selectBtn = new JButton("📂 选择文件（Ctrl多选）");
        selectBtn.setFont(new Font("微软雅黑", Font.BOLD, 14));
        fileLabel = new JLabel("未选择任何文件");
        fileLabel.setForeground(Color.GRAY);
        filePanel.add(selectBtn);
        filePanel.add(fileLabel);

        // 统计信息区域
        JPanel infoPanel = new JPanel(new GridLayout(2, 2, 10, 5));
        infoPanel.setBorder(BorderFactory.createTitledBorder("统计信息"));
        infoPanel.add(new JLabel("⏱️ 总处理时间："));
        timeLabel = new JLabel("-- ms");
        infoPanel.add(timeLabel);
        infoPanel.add(new JLabel("📝 总唯一单词数："));
        wordCountLabel = new JLabel("--");
        infoPanel.add(wordCountLabel);

        topPanel.add(filePanel, BorderLayout.NORTH);
        topPanel.add(infoPanel, BorderLayout.CENTER);

        // ========== 中间区域：结果显示 ==========
        resultArea = new JTextArea();
        resultArea.setEditable(false);
        resultArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        JScrollPane scrollPane = new JScrollPane(resultArea);
        scrollPane.setBorder(BorderFactory.createTitledBorder("处理日志与词频结果"));

        // ========== 底部面板 ==========
        JPanel bottomPanel = new JPanel(new BorderLayout(10, 5));
        bottomPanel.setBorder(BorderFactory.createEmptyBorder(5, 10, 10, 10));

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.CENTER));
        startBtn = new JButton("⚡ 开始并行批量统计");
        startBtn.setFont(new Font("微软雅黑", Font.BOLD, 14));
        startBtn.setEnabled(false);
        clearBtn = new JButton("🗑️ 清空结果");
        buttonPanel.add(startBtn);
        buttonPanel.add(clearBtn);

        // 进度条
        progressBar = new JProgressBar();
        progressBar.setStringPainted(true);
        progressBar.setVisible(false);

        bottomPanel.add(buttonPanel, BorderLayout.NORTH);
        bottomPanel.add(progressBar, BorderLayout.SOUTH);

        // 组装
        frame.add(topPanel, BorderLayout.NORTH);
        frame.add(scrollPane, BorderLayout.CENTER);
        frame.add(bottomPanel, BorderLayout.SOUTH);

        // ========== 事件监听 ==========
        selectBtn.addActionListener(e -> selectMultipleFiles());

        startBtn.addActionListener(e -> {
            if (selectedFiles.isEmpty()) {
                JOptionPane.showMessageDialog(frame, "请先选择文件！", "提示", JOptionPane.WARNING_MESSAGE);
                return;
            }
            new Thread(this::runBatchParallel).start();
        });

        clearBtn.addActionListener(e -> {
            resultArea.setText("");
            wordCountLabel.setText("--");
            timeLabel.setText("-- ms");
            selectedFiles.clear();
            fileLabel.setText("未选择任何文件");
            fileLabel.setForeground(Color.GRAY);
            startBtn.setEnabled(false);
            globalWordCount = null;
        });

        frame.setVisible(true);
    }

    /**
     * 选择多个文件（Ctrl 多选）
     */
    private void selectMultipleFiles() {
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("选择多个文本文件（按住 Ctrl 可选择多个）");
        fileChooser.setMultiSelectionEnabled(true);

        FileNameExtensionFilter filter = new FileNameExtensionFilter(
                "文本文件 (*.txt, *.java, *.c, *.py, *.md, *.log, *.xml)",
                "txt", "java", "c", "cpp", "py", "md", "log", "xml"
        );
        fileChooser.setFileFilter(filter);
        fileChooser.setCurrentDirectory(new File(System.getProperty("user.home")));

        // 显示提示信息
        JOptionPane.showMessageDialog(frame,
                "💡 提示：按住 Ctrl 键（Mac 按 Command 键）可以同时选择多个文件",
                "多选提示", JOptionPane.INFORMATION_MESSAGE);

        int result = fileChooser.showOpenDialog(frame);
        if (result == JFileChooser.APPROVE_OPTION) {
            File[] files = fileChooser.getSelectedFiles();
            selectedFiles.clear();
            selectedFiles.addAll(Arrays.asList(files));

            // 更新界面显示
            if (selectedFiles.size() == 1) {
                fileLabel.setText(selectedFiles.get(0).getAbsolutePath());
            } else {
                fileLabel.setText("已选择 " + selectedFiles.size() + " 个文件");
            }
            fileLabel.setForeground(Color.BLACK);
            startBtn.setEnabled(true);

            // 在结果区显示文件列表
            StringBuilder sb = new StringBuilder();
            sb.append("========== 已选择 ").append(selectedFiles.size()).append(" 个文件 ==========\n");
            for (int i = 0; i < selectedFiles.size(); i++) {
                sb.append("  ").append(i + 1).append(". ").append(selectedFiles.get(i).getName()).append("\n");
            }
            int cores = Runtime.getRuntime().availableProcessors();
            sb.append("\n⚡ 并行配置：\n");
            sb.append("   - 文件级并行：线程池大小 = ").append(cores).append("（CPU 核心数）\n");
            sb.append("   - 文件内并行：Fork/Join 框架，阈值 = ").append(THRESHOLD).append(" 行\n");
            sb.append("\n点击「开始并行批量统计」将同时处理多个文件\n");
            resultArea.setText(sb.toString());
        }
    }

    /**
     * 执行批量并行词频统计
     * 第一层并行：线程池，每个文件一个任务
     * 第二层并行：每个文件内部用 Fork/Join 分治统计
     */
    private void runBatchParallel() {
        if (selectedFiles.isEmpty()) return;

        // 禁用按钮，显示进度条
        startBtn.setEnabled(false);
        selectBtn.setEnabled(false);
        clearBtn.setEnabled(false);
        progressBar.setVisible(true);
        progressBar.setMaximum(selectedFiles.size());
        progressBar.setValue(0);
        progressBar.setString("准备就绪...");

        // 清空并初始化全局结果
        globalWordCount = new ConcurrentHashMap<>();

        // 用于记录每个文件的处理结果和耗时
        ConcurrentHashMap<File, FileResult> fileResults = new ConcurrentHashMap<>();

        StringBuilder log = new StringBuilder();
        log.append("========== 并行批量统计开始 ==========\n");
        log.append("共 ").append(selectedFiles.size()).append(" 个文件\n");
        int cores = Runtime.getRuntime().availableProcessors();
        log.append("线程池大小：").append(cores).append("\n");
        log.append("每个文件内部使用 Fork/Join 分治统计\n\n");
        resultArea.setText(log.toString());

        long totalStartTime = System.currentTimeMillis();

        // 创建第一层线程池（文件级并行）
        fileExecutor = Executors.newFixedThreadPool(cores);

        // 提交所有文件处理任务
        List<Future<FileResult>> futures = new ArrayList<>();
        for (File file : selectedFiles) {
            Future<FileResult> future = fileExecutor.submit(() -> processSingleFile(file));
            futures.add(future);
        }

        // 等待所有任务完成并收集结果
        int completedCount = 0;
        for (Future<FileResult> future : futures) {
            try {
                FileResult fileResult = future.get();  // 阻塞等待
                fileResults.put(fileResult.file, fileResult);
                completedCount++;

                // 更新进度条和日志
                final int current = completedCount;
                SwingUtilities.invokeLater(() -> {
                    progressBar.setValue(current);
                    progressBar.setString("已完成 " + current + " / " + selectedFiles.size());

                    StringBuilder sb = new StringBuilder(resultArea.getText());
                    sb.append("✅ [").append(current).append("/").append(selectedFiles.size()).append("] ")
                            .append(fileResult.file.getName())
                            .append(" - 耗时 ").append(fileResult.timeMs).append(" ms")
                            .append("，单词数 ").append(fileResult.wordCount)
                            .append("（内部 Fork/Join 并行）\n");
                    resultArea.setText(sb.toString());
                    resultArea.setCaretPosition(resultArea.getDocument().getLength());
                });

                // 合并到全局结果
                for (Map.Entry<String, Integer> entry : fileResult.wordCountMap.entrySet()) {
                    globalWordCount.merge(entry.getKey(), entry.getValue(), Integer::sum);
                }

            } catch (InterruptedException | ExecutionException e) {
                e.printStackTrace();
                SwingUtilities.invokeLater(() -> {
                    StringBuilder sb = new StringBuilder(resultArea.getText());
                    sb.append("❌ 任务执行失败: ").append(e.getMessage()).append("\n");
                    resultArea.setText(sb.toString());
                });
            }
        }

        long totalEndTime = System.currentTimeMillis();
        long totalTime = totalEndTime - totalStartTime;

        // 关闭线程池
        fileExecutor.shutdown();

        // 输出最终汇总结果
        StringBuilder finalLog = new StringBuilder();
        finalLog.append("\n========== 汇总结果 ==========\n");
        finalLog.append("成功处理: ").append(fileResults.size()).append(" / ").append(selectedFiles.size()).append(" 个文件\n");
        finalLog.append("总处理时间: ").append(totalTime).append(" ms\n");
        finalLog.append("所有文件合并后的唯一单词总数: ").append(globalWordCount.size()).append("\n\n");

        finalLog.append("========== 各文件处理详情 ==========\n");
        for (File file : selectedFiles) {
            FileResult fr = fileResults.get(file);
            if (fr != null) {
                finalLog.append("  • ").append(file.getName())
                        .append(": ").append(fr.timeMs).append(" ms, ")
                        .append(fr.wordCount).append(" 个单词\n");
            } else {
                finalLog.append("  • ").append(file.getName()).append(": 处理失败\n");
            }
        }

        finalLog.append("\n========== 词频统计结果（按词频降序 TOP 50） ==========\n");
        finalLog.append(String.format("%-25s %s\n", "单词", "出现次数"));
        finalLog.append("----------------------------------------\n");

        globalWordCount.entrySet().stream()
                .sorted((e1, e2) -> e2.getValue().compareTo(e1.getValue()))
                .limit(50)
                .forEach(entry -> finalLog.append(String.format("%-25s %d\n", entry.getKey(), entry.getValue())));

        if (globalWordCount.size() > 50) {
            finalLog.append("\n... 还有 ").append(globalWordCount.size() - 50).append(" 个单词未显示\n");
        }

        final String finalText = finalLog.toString();
        SwingUtilities.invokeLater(() -> {
            resultArea.setText(finalText);
            resultArea.setCaretPosition(0);
            timeLabel.setText(totalTime + " ms");
            wordCountLabel.setText(String.valueOf(globalWordCount.size()));
            progressBar.setVisible(false);
            startBtn.setEnabled(true);
            selectBtn.setEnabled(true);
            clearBtn.setEnabled(true);

            JOptionPane.showMessageDialog(frame,
                    "✅ 并行批量统计完成！\n\n" +
                            "处理文件数: " + fileResults.size() + "\n" +
                            "总处理时间: " + totalTime + " ms\n" +
                            "总唯一单词数: " + globalWordCount.size() + "\n\n" +
                            "并行配置：\n" +
                            "  • 文件级并行：线程池（" + cores + " 线程）\n" +
                            "  • 文件内并行：Fork/Join 分治",
                    "完成", JOptionPane.INFORMATION_MESSAGE);
        });
    }

    /**
     * 处理单个文件（文件内使用 Fork/Join 并行）
     * @param file 文件对象
     * @return 文件处理结果
     */
    private FileResult processSingleFile(File file) {
        long startTime = System.currentTimeMillis();

        try {
            // 读取所有行
            List<String> lines = java.nio.file.Files.readAllLines(file.toPath());

            // 创建 Fork/Join 任务
            WordCountTask task = new WordCountTask(lines, 0, lines.size());
            Map<String, Integer> wordCountMap = forkJoinPool.invoke(task);

            long endTime = System.currentTimeMillis();

            return new FileResult(file, wordCountMap, endTime - startTime, wordCountMap.size());

        } catch (IOException e) {
            long endTime = System.currentTimeMillis();
            return new FileResult(file, new HashMap<>(), endTime - startTime, 0, e.getMessage());
        }
    }

    /**
     * 文件处理结果封装类
     */
    private static class FileResult {
        File file;
        Map<String, Integer> wordCountMap;
        long timeMs;
        int wordCount;
        String error;

        FileResult(File file, Map<String, Integer> wordCountMap, long timeMs, int wordCount) {
            this(file, wordCountMap, timeMs, wordCount, null);
        }

        FileResult(File file, Map<String, Integer> wordCountMap, long timeMs, int wordCount, String error) {
            this.file = file;
            this.wordCountMap = wordCountMap;
            this.timeMs = timeMs;
            this.wordCount = wordCount;
            this.error = error;
        }
    }

    /**
     * Fork/Join 任务类（文件内部分治并行）
     */
    private static class WordCountTask extends RecursiveTask<Map<String, Integer>> {
        private final List<String> lines;
        private final int start;
        private final int end;

        public WordCountTask(List<String> lines, int start, int end) {
            this.lines = lines;
            this.start = start;
            this.end = end;
        }

        @Override
        protected Map<String, Integer> compute() {
            // 如果任务足够小，直接计算
            if (end - start <= THRESHOLD) {
                return computeDirectly();
            }

            // 否则拆分成两个子任务
            int mid = (start + end) / 2;
            WordCountTask leftTask = new WordCountTask(lines, start, mid);
            WordCountTask rightTask = new WordCountTask(lines, mid, end);

            // 并行执行两个子任务
            leftTask.fork();
            Map<String, Integer> rightResult = rightTask.compute();
            Map<String, Integer> leftResult = leftTask.join();

            // 合并结果
            return mergeResults(leftResult, rightResult);
        }

        private Map<String, Integer> computeDirectly() {
            Map<String, Integer> wordCountMap = new HashMap<>();

            for (int i = start; i < end; i++) {
                String line = lines.get(i);
                if (line == null || line.trim().isEmpty()) {
                    continue;
                }

                line = line.toLowerCase();
                String[] words = line.split("[^a-z]+");

                for (String word : words) {
                    if (!word.isEmpty()) {
                        wordCountMap.put(word, wordCountMap.getOrDefault(word, 0) + 1);
                    }
                }
            }

            return wordCountMap;
        }

        private Map<String, Integer> mergeResults(Map<String, Integer> map1, Map<String, Integer> map2) {
            Map<String, Integer> result;
            Map<String, Integer> smaller;

            if (map1.size() >= map2.size()) {
                result = new HashMap<>(map1);
                smaller = map2;
            } else {
                result = new HashMap<>(map2);
                smaller = map1;
            }

            for (Map.Entry<String, Integer> entry : smaller.entrySet()) {
                result.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }

            return result;
        }
    }

    /**
     * 主函数
     */
    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {
            e.printStackTrace();
        }

        SwingUtilities.invokeLater(ParallelWordCount::new);
    }
}
package GUI;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.*;
import java.util.List;

/**
 * 串行词频统计系统 - 支持批量多文件串行处理
 * 功能：通过界面选择单个或多个文件，逐个串行统计每个文件的词频
 */
public class SerialWordCountGUI {

    // UI 组件
    private JFrame frame;
    private JTextArea resultArea;
    private JLabel fileLabel;
    private JLabel timeLabel;
    private JLabel wordCountLabel;
    private JProgressBar progressBar;
    private JButton startBtn;
    private JButton selectBtn;

    // 批量文件列表
    private List<File> selectedFiles = new ArrayList<>();

    // 统计结果
    private Map<String, Integer> globalWordCount;
    private long totalProcessTime;

    public SerialWordCountGUI() {
        initUI();
    }

    /**
     * 初始化用户界面
     */
    private void initUI() {
        frame = new JFrame("串行词频统计系统 - 支持批量处理");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(850, 650);
        frame.setLocationRelativeTo(null);

        // 使用 BorderLayout 布局
        frame.setLayout(new BorderLayout(10, 10));

        // ========== 顶部面板：文件选择和统计信息 ==========
        JPanel topPanel = new JPanel(new BorderLayout(10, 5));
        topPanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        // 文件选择区域
        JPanel filePanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        selectBtn = new JButton("📂 选择文件（可多选）");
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
        scrollPane.setBorder(BorderFactory.createTitledBorder("词频统计结果"));

        // ========== 底部面板：操作按钮和进度条 ==========
        JPanel bottomPanel = new JPanel(new BorderLayout(10, 5));
        bottomPanel.setBorder(BorderFactory.createEmptyBorder(5, 10, 10, 10));

        // 按钮区域
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.CENTER));
        startBtn = new JButton("▶ 开始串行统计");
        startBtn.setFont(new Font("微软雅黑", Font.BOLD, 14));
        startBtn.setEnabled(false);
        JButton clearBtn = new JButton("🗑️ 清空结果");
        buttonPanel.add(startBtn);
        buttonPanel.add(clearBtn);

        // 进度条
        progressBar = new JProgressBar();
        progressBar.setStringPainted(true);
        progressBar.setVisible(false);

        bottomPanel.add(buttonPanel, BorderLayout.NORTH);
        bottomPanel.add(progressBar, BorderLayout.SOUTH);

        // 组装主界面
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
            new Thread(this::runBatchWordCount).start();
        });

        clearBtn.addActionListener(e -> {
            resultArea.setText("");
            wordCountLabel.setText("--");
            timeLabel.setText("-- ms");
            selectedFiles.clear();
            fileLabel.setText("未选择任何文件");
            fileLabel.setForeground(Color.GRAY);
            startBtn.setEnabled(false);
        });

        frame.setVisible(true);
    }

    /**
     * 选择多个文件
     */
    private void selectMultipleFiles() {
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("选择一个或多个文本文件");
        fileChooser.setMultiSelectionEnabled(true);  // 启用多选

        // 设置文件类型过滤器
        FileNameExtensionFilter filter = new FileNameExtensionFilter(
                "文本文件 (*.txt, *.java, *.c, *.py, *.md, *.log, *.xml)",
                "txt", "java", "c", "cpp", "py", "md", "log", "xml"
        );
        fileChooser.setFileFilter(filter);

        // 默认打开当前用户目录
        fileChooser.setCurrentDirectory(new File(System.getProperty("user.home")));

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
            sb.append("已选择 ").append(selectedFiles.size()).append(" 个文件：\n");
            for (int i = 0; i < selectedFiles.size(); i++) {
                sb.append("  ").append(i + 1).append(". ").append(selectedFiles.get(i).getName()).append("\n");
            }
            sb.append("\n点击「开始串行统计」将按顺序逐个处理这些文件\n");
            resultArea.setText(sb.toString());
        }
    }

    /**
     * 执行批量串行词频统计
     */
    private void runBatchWordCount() {
        if (selectedFiles.isEmpty()) return;

        // 禁用按钮，显示进度条
        startBtn.setEnabled(false);
        selectBtn.setEnabled(false);
        progressBar.setVisible(true);
        progressBar.setMaximum(selectedFiles.size());
        progressBar.setValue(0);
        progressBar.setStringPainted(true);

        // 重置全局结果
        globalWordCount = new HashMap<>();

        StringBuilder totalLog = new StringBuilder();
        totalLog.append("========== 串行批量统计开始 ==========\n");
        totalLog.append("共 ").append(selectedFiles.size()).append(" 个文件\n");
        totalLog.append("处理顺序：按选择顺序逐个处理\n\n");
        resultArea.setText(totalLog.toString());

        long totalStartTime = System.currentTimeMillis();

        // 逐个处理文件
        for (int i = 0; i < selectedFiles.size(); i++) {
            File file = selectedFiles.get(i);
            final int currentIndex = i + 1;

            // 更新进度显示
            SwingUtilities.invokeLater(() -> {
                progressBar.setValue(currentIndex);
                progressBar.setString("正在处理: " + file.getName() + " (" + currentIndex + "/" + selectedFiles.size() + ")");
            });

            // 追加处理日志
            totalLog.append("[").append(currentIndex).append("/").append(selectedFiles.size())
                    .append("] 正在处理: ").append(file.getName()).append("\n");
            resultArea.setText(totalLog.toString());
            resultArea.setCaretPosition(resultArea.getDocument().getLength());

            long fileStartTime = System.currentTimeMillis();

            try {
                // 统计当前文件
                Map<String, Integer> fileResult = countWordsSerial(file);
                long fileEndTime = System.currentTimeMillis();

                // 合并到全局结果
                for (Map.Entry<String, Integer> entry : fileResult.entrySet()) {
                    globalWordCount.put(entry.getKey(),
                            globalWordCount.getOrDefault(entry.getKey(), 0) + entry.getValue());
                }

                // 记录文件统计结果
                totalLog.append("    ✅ 完成！耗时 ").append(fileEndTime - fileStartTime)
                        .append(" ms，本文件唯一单词数: ").append(fileResult.size()).append("\n\n");

            } catch (IOException e) {
                totalLog.append("    ❌ 失败: ").append(e.getMessage()).append("\n\n");
            }

            // 实时更新界面
            final String currentLog = totalLog.toString();
            SwingUtilities.invokeLater(() -> {
                resultArea.setText(currentLog);
                resultArea.setCaretPosition(resultArea.getDocument().getLength());
            });
        }

        long totalEndTime = System.currentTimeMillis();
        totalProcessTime = totalEndTime - totalStartTime;

        // 输出最终汇总结果
        totalLog.append("========== 汇总结果 ==========\n");
        totalLog.append("总处理时间: ").append(totalProcessTime).append(" ms\n");
        totalLog.append("所有文件合并后的唯一单词总数: ").append(globalWordCount.size()).append("\n\n");
        totalLog.append("========== 词频统计结果（按词频降序 TOP 50） ==========\n");
        totalLog.append(String.format("%-25s %s\n", "单词", "出现次数"));
        totalLog.append("----------------------------------------\n");

        // 按词频降序排序，显示前50个
        globalWordCount.entrySet().stream()
                .sorted((e1, e2) -> e2.getValue().compareTo(e1.getValue()))
                .limit(50)
                .forEach(entry -> totalLog.append(String.format("%-25s %d\n", entry.getKey(), entry.getValue())));

        if (globalWordCount.size() > 50) {
            totalLog.append("\n... 还有 ").append(globalWordCount.size() - 50).append(" 个单词未显示\n");
        }

        final String finalLog = totalLog.toString();
        SwingUtilities.invokeLater(() -> {
            resultArea.setText(finalLog);
            timeLabel.setText(totalProcessTime + " ms");
            wordCountLabel.setText(String.valueOf(globalWordCount.size()));
            progressBar.setVisible(false);
            startBtn.setEnabled(true);
            selectBtn.setEnabled(true);

            JOptionPane.showMessageDialog(frame,
                    "批量统计完成！\n" +
                            "处理文件数: " + selectedFiles.size() + "\n" +
                            "总处理时间: " + totalProcessTime + " ms\n" +
                            "总唯一单词数: " + globalWordCount.size(),
                    "完成", JOptionPane.INFORMATION_MESSAGE);
        });
    }

    /**
     * 串行词频统计核心方法（处理单个文件）
     * @param file 文件对象
     * @return 词频映射
     * @throws IOException 文件读取异常
     */
    private Map<String, Integer> countWordsSerial(File file) throws IOException {
        Map<String, Integer> wordCountMap = new HashMap<>();

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                // 转小写
                line = line.toLowerCase();

                // 按非字母字符分割
                String[] words = line.split("[^a-z]+");

                for (String word : words) {
                    if (!word.isEmpty()) {
                        wordCountMap.put(word, wordCountMap.getOrDefault(word, 0) + 1);
                    }
                }
            }
        }

        return wordCountMap;
    }

    /**
     * 主函数
     */
    public static void main(String[] args) {
        // 设置 Swing 外观为系统风格
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {
            e.printStackTrace();
        }

        // 在事件调度线程中启动 GUI
        SwingUtilities.invokeLater(SerialWordCountGUI::new);
    }
}
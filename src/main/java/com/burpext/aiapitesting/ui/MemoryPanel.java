package com.burpext.aiapitesting.ui;

import com.burpext.aiapitesting.model.PentestMemory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.tree.*;
import java.awt.*;
import java.util.List;
import java.util.Map;

/**
 * MemoryPanel — the pentester's notebook visualized as a tree.
 *
 * Shows the accumulated PentestMemory in a structured tree view:
 *   📚 Pentest Memory
 *   ├── 🎯 Target
 *   ├── 🔗 Endpoints (N discovered)
 *   ├── 🔑 Tokens
 *   ├── 👤 User 1 Resources
 *   ├── 👤 User 2 Resources
 *   └── 📋 Test History (N tests, M critical)
 *
 * Refreshed after each analysis run.
 */
public class MemoryPanel extends JPanel {

    private static final Color BG = new Color(0x1e, 0x20, 0x2a);
    private static final Color TREE_BG = new Color(0x22, 0x24, 0x2e);
    private static final Color TEXT = new Color(0xd0, 0xd0, 0xe8);
    private static final Color TEXT_DIM = new Color(0x77, 0x77, 0x99);
    private static final Color CRITICAL_COLOR = new Color(0xff, 0x66, 0x66);
    private static final Color SUCCESS_COLOR = new Color(0x66, 0xdd, 0x88);

    private final DefaultTreeModel treeModel;
    private final JTree tree;
    private DefaultMutableTreeNode root;

    private JLabel summaryLabel;

    public MemoryPanel() {
        setLayout(new BorderLayout());
        setBackground(BG);

        // Header
        JLabel header = new JLabel("  🧠 Pentest Memory");
        header.setFont(new Font("Segoe UI", Font.BOLD, 12));
        header.setForeground(new Color(0xaa, 0xaa, 0xff));
        header.setBackground(new Color(0x17, 0x18, 0x22));
        header.setOpaque(true);
        header.setBorder(new EmptyBorder(8, 10, 8, 0));
        add(header, BorderLayout.NORTH);

        // Tree
        root = new DefaultMutableTreeNode("📚 Pentest Memory (empty)");
        treeModel = new DefaultTreeModel(root);
        tree = new JTree(treeModel);
        tree.setBackground(TREE_BG);
        tree.setForeground(TEXT);
        tree.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        tree.setRowHeight(22);
        tree.setBorder(new EmptyBorder(4, 8, 4, 4));
        tree.setRootVisible(true);
        tree.setShowsRootHandles(true);

        // Custom renderer
        tree.setCellRenderer(new MemoryTreeRenderer());

        JScrollPane scroll = new JScrollPane(tree);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setBackground(TREE_BG);
        scroll.getViewport().setBackground(TREE_BG);
        add(scroll, BorderLayout.CENTER);

        // Summary bar at bottom
        summaryLabel = new JLabel("  No data yet — record sessions to populate memory");
        summaryLabel.setFont(new Font("Segoe UI", Font.ITALIC, 10));
        summaryLabel.setForeground(TEXT_DIM);
        summaryLabel.setBackground(new Color(0x17, 0x18, 0x22));
        summaryLabel.setOpaque(true);
        summaryLabel.setBorder(new EmptyBorder(5, 10, 5, 0));
        add(summaryLabel, BorderLayout.SOUTH);
    }

    /**
     * Refresh the tree from a PentestMemory object.
     * Called on EDT after each analysis/merge.
     */
    public void refresh(PentestMemory memory) {
        SwingUtilities.invokeLater(() -> {
            root = new DefaultMutableTreeNode("📚 Pentest Memory");

            // Target
            String target = memory.target != null ? memory.target : "Unknown";
            root.add(new DefaultMutableTreeNode("🎯 Target: " + target));

            // Endpoints
            DefaultMutableTreeNode endpointsNode = new DefaultMutableTreeNode(
                    "🔗 Endpoints (" + memory.discoveredEndpoints.size() + " discovered)");
            int count = 0;
            for (PentestMemory.DiscoveredEndpoint ep : memory.discoveredEndpoints) {
                if (count++ > 50) { // Show max 50 in tree
                    endpointsNode.add(new DefaultMutableTreeNode("  ... and " +
                            (memory.discoveredEndpoints.size() - 50) + " more"));
                    break;
                }
                String auth = ep.requiresAuth ? " 🔒" : " 🔓";
                endpointsNode.add(new DefaultMutableTreeNode(
                        ep.method + " " + ep.pathTemplate + auth));
            }
            root.add(endpointsNode);

            // User 1 tokens + resources
            root.add(buildUserNode("user1", memory));

            // User 2 tokens + resources
            root.add(buildUserNode("user2", memory));

            // Test history
            long critical = memory.criticalCount();
            DefaultMutableTreeNode historyNode = new DefaultMutableTreeNode(
                    "📋 Test History (" + memory.testHistory.size() + " tests" +
                    (critical > 0 ? ", 🚨 " + critical + " CRITICAL" : "") + ")");
            int hCount = 0;
            for (int i = memory.testHistory.size() - 1; i >= 0 && hCount < 20; i--, hCount++) {
                PentestMemory.TestCaseResult r = memory.testHistory.get(i);
                String icon = switch (r.verdict) {
                    case "CRITICAL" -> "🚨";
                    case "PASS" -> "✅";
                    case "FAIL" -> "❌";
                    default -> "⚪";
                };
                historyNode.add(new DefaultMutableTreeNode(
                        icon + " " + r.testId + " — " + r.method + " " + shortenPath(r.urlResolved)));
            }
            root.add(historyNode);

            treeModel.setRoot(root);
            expandAll();

            // Update summary
            summaryLabel.setText("  📁 " + memory.discoveredEndpoints.size() + " endpoints · " +
                    memory.testHistory.size() + " tests · " +
                    (critical > 0 ? "🚨 " + critical + " critical findings" : "No critical findings") +
                    " · " + memory.sessions.size() + " sessions");
        });
    }

    private DefaultMutableTreeNode buildUserNode(String userLabel, PentestMemory memory) {
        String displayName = "user1".equals(userLabel) ? "User 1" : "User 2";
        PentestMemory.UserAuth auth = memory.authTokens.get(userLabel);

        boolean hasToken = auth != null && (auth.bearerToken != null || !auth.cookies.isEmpty());
        String tokenStr = hasToken ? "🔑 Token: ✓ captured" : "🔑 Token: ✗ none";

        DefaultMutableTreeNode userNode = new DefaultMutableTreeNode(
                "👤 " + displayName + (hasToken ? " [active]" : " [no token]"));
        userNode.add(new DefaultMutableTreeNode(tokenStr));

        // User IDs
        List<String> ids = memory.userIdentifiers.getOrDefault(userLabel, List.of());
        DefaultMutableTreeNode idsNode = new DefaultMutableTreeNode("🆔 User IDs (" + ids.size() + ")");
        for (String id : ids) idsNode.add(new DefaultMutableTreeNode("  " + id));
        userNode.add(idsNode);

        // Resource map
        Map<String, List<String>> resources = memory.resourceMap.getOrDefault(userLabel, Map.of());
        DefaultMutableTreeNode resNode = new DefaultMutableTreeNode(
                "📦 Resources (" + resources.values().stream().mapToInt(List::size).sum() + " IDs)");
        resources.forEach((type, vals) -> {
            DefaultMutableTreeNode typeNode = new DefaultMutableTreeNode(type + ": [" +
                    String.join(", ", vals.subList(0, Math.min(5, vals.size()))) +
                    (vals.size() > 5 ? "..." : "") + "]");
            resNode.add(typeNode);
        });
        userNode.add(resNode);

        return userNode;
    }

    private void expandAll() {
        for (int i = 0; i < tree.getRowCount(); i++) {
            tree.expandRow(i);
        }
    }

    private String shortenPath(String url) {
        if (url == null) return "";
        try {
            String path = new java.net.URI(url).getPath();
            return path != null ? path : url;
        } catch (Exception e) { return url; }
    }

    // ── Custom Cell Renderer ──────────────────────────────────────────────────

    private static class MemoryTreeRenderer extends DefaultTreeCellRenderer {
        private static final Color TREE_BG = new Color(0x22, 0x24, 0x2e);
        private static final Color TEXT = new Color(0xd0, 0xd0, 0xe8);
        private static final Color SELECTED_BG = new Color(0x38, 0x38, 0x55);

        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value,
                boolean selected, boolean expanded, boolean leaf, int row, boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);

            setBackground(selected ? SELECTED_BG : TREE_BG);
            setForeground(TEXT);
            setFont(new Font("Segoe UI", Font.PLAIN, 11));
            setLeafIcon(null);
            setOpenIcon(null);
            setClosedIcon(null);
            setOpaque(true);

            // Colorize critical lines
            String text = value.toString();
            if (text.contains("CRITICAL") || text.contains("🚨")) {
                setForeground(new Color(0xff, 0x66, 0x66));
                setFont(new Font("Segoe UI", Font.BOLD, 11));
            } else if (text.contains("✅")) {
                setForeground(new Color(0x66, 0xdd, 0x88));
            } else if (text.contains("❌")) {
                setForeground(new Color(0xdd, 0xaa, 0x44));
            }

            return this;
        }
    }
}

package src;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public class Game {
    private ArrayList<Level> levels;
    private int curlevelI;

    private GamePanel panel;

    public Game() {
        levels = new ArrayList<>();
        readLevels();
    }
    public void setPanel(GamePanel panel) {
        this.panel = panel;
    }

    public void update() {
        if (panel != null) {
            panel.repaint();
        }
    }

    public Level getCurLevel() {
        return levels.get(curlevelI);
    }

    private void readLevels() {
        Path dir = Paths.get("levels");
        if (!Files.isDirectory(dir)) {
            throw new IllegalStateException("levels directory does not exist: "
                    + dir.toAbsolutePath());
        }

        // Any failure while listing the directory or parsing a level is fatal:
        // the exception propagates out and stops the program.
        try (Stream<Path> files = Files.list(dir)) {
            // Sort by the integer in each "leveln.txt" name, lowest n first.
            List<Path> levelFiles = files
                    .filter(Files::isRegularFile)
                    .sorted(Comparator.comparingInt(Game::levelNumber))
                    .toList();

            for (Path file : levelFiles) {
                levels.add(parseLevel(file));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read levels directory: "
                    + dir.toAbsolutePath(), e);
        }
    }

    // Every level file is named "leveln.txt", so the number n starts at index 5
    // of the file name (right after "level") and runs to the end, minus ".txt".
    private static int levelNumber(Path file) {
        String name = file.getFileName().toString();
        return Integer.parseInt(name.substring(5, name.length() - 4));
    }

    // Parses a single level file into a level object
    private Level parseLevel(Path file) {
        List<String> lines;
        try {
            lines = Files.readAllLines(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read level file: "
                    + file.toAbsolutePath(), e);
        }

        if (lines.isEmpty() || lines.get(0).trim().isEmpty()) {
            throw new IllegalStateException("Level file " + file.toAbsolutePath()
                    + " is missing its dimension header.");
        }

        // First line holds the grid dimensions "x y z".
        String[] dims = lines.get(0).trim().split("\\s+");
        if (dims.length < 3) {
            throw new IllegalStateException("Level file " + file.toAbsolutePath()
                    + " has a malformed header: expected 'x y z' but got '"
                    + lines.get(0).trim() + "'.");
        }

        int x = Integer.parseInt(dims[0]);
        int y = Integer.parseInt(dims[1]);
        int z = Integer.parseInt(dims[2]);
        if (x <= 0 || y <= 0 || z <= 0) {
            throw new IllegalStateException("Level file " + file.toAbsolutePath()
                    + " has non-positive dimensions: " + x + ", " + y + ", " + z + ".");
        }

        int[][][] board = new int[x][y][z];

        // Remaining lines are z-level blocks separated by blank lines, ordered
        // from the lowest z to the highest. A blank line advances to the next z.
        int currentZ = 0;
        int currentY = 0;
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);

            if (line.trim().isEmpty()) {
                currentY = 0;
                currentZ++;
                continue;
            }

            if (currentZ >= z) {
                throw new IllegalStateException("Level file " + file.toAbsolutePath()
                        + " declares z=" + z + " but contains more z-levels.");
            }
            if (currentY >= y) {
                throw new IllegalStateException("Level file " + file.toAbsolutePath()
                        + " declares y=" + y + " but contains more rows in z-level "
                        + currentZ + ".");
            }

            String[] tokens = line.trim().split("\\s+"); // allows for multiple spaces between tiles
            if (tokens.length < x) {
                throw new IllegalStateException("Level file " + file.toAbsolutePath()
                        + " declares x=" + x + " but row has only " + tokens.length
                        + " value(s) in z-level " + currentZ + ", row " + currentY + ".");
            }
            for (int xx = 0; xx < x; xx++) {
                board[xx][currentY][currentZ] = Integer.parseInt(tokens[xx]);
            }
            currentY++;
        }

        return new Level(board);
    }
}
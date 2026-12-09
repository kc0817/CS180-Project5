package main;

import java.util.ArrayList;

import tiles.EmptyTile;
import tiles.Tile;
import entities.Boar;
import entities.Wolf;

public class Debugger implements Runnable {
    private Game game;
    public Debugger(Game game) {
        this.game = game;
    }

    @Override
    public void run() {
        while (true) {
            String input = IO.readln(">");
            if (input == null) {
                // stdin closed; stop the debugger cleanly.
                return;
            }
            String trimmed = input.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String[] parts = trimmed.split("\\s+");
            switch (parts[0]) {
                case "player":
                    IO.println(game.getPlayer());
                case "board":
                    handleBoard(parts);
                    break;
                case "wolves":
                    for (Wolf w : game.level().getWolves())
                        IO.print(w);
                case "boars":
                    for (Boar b : game.level().getBoars())
                        IO.println(b);
                    break;
                default:
                    IO.println("Unknown command: " + parts[0]);
                    break;
            }
        }
    }

    // board <dim> <index>, where dim is x, y, or z and index is a number.
    // Prints the 2D slice of the current level's board at that fixed index.
    private void handleBoard(String[] parts) {
        if (parts.length != 3) {
            IO.println("Usage: board <x|y|z> <index>");
            return;
        }
        String dim = parts[1].toLowerCase();
        int index;
        try {
            index = Integer.parseInt(parts[2]);
        } catch (NumberFormatException e) {
            IO.println("Error: index must be a number: " + parts[2]);
            return;
        }
        Level level = game.getCurLevel();
        int xDim = level.getXDim();
        int yDim = level.getYDim();
        int zDim = level.getZDim();

        // A z-slice matches the level-file orientation: one row per y, columns
        // run across x (the parser stores board[x][y][z]).
        switch (dim) {
            case "z":
                if (!inRange(index, zDim)) {
                    IO.println("Error: z index out of range [0, " + (zDim - 1) + "]: " + index);
                    return;
                }
                printSlice("z = " + index, yDim, xDim,
                        (c, r) -> label(level.tileAt(c, r, index)));
                break;
            case "y":
                if (!inRange(index, yDim)) {
                    IO.println("Error: y index out of range [0, " + (yDim - 1) + "]: " + index);
                    return;
                }
                printSlice("y = " + index, zDim, xDim,
                        (c, r) -> label(level.tileAt(c, index, r)));
                break;
            case "x":
                if (!inRange(index, xDim)) {
                    IO.println("Error: x index out of range [0, " + (xDim - 1) + "]: " + index);
                    return;
                }
                printSlice("x = " + index, zDim, yDim,
                        (c, r) -> label(level.tileAt(index, c, r)));
                break;
            default:
                IO.println("Error: dim must be x, y, or z: " + parts[1]);
                break;
        }
    }

    // Short label for a board cell: empty renders as "." to keep mostly-empty levels
    // readable; every other tile shows its name.
    private static String label(Tile t) {
        return (t == null || t instanceof EmptyTile) ? "." : t.name();
    }

    // Prints a header followed by a grid of tile labels. cell(col, row) supplies the
    // value at each position. Columns are right-aligned to the widest label.
    private void printSlice(String header, int rows, int cols, TileCell cell) {
        // Compute the widest label so we can pick a consistent column width.
        int width = 1;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                width = Math.max(width, cell.get(c, r).length());
            }
        }
        String fmt = "%" + width + "s";
        IO.println(header + ":");
        for (int r = 0; r < rows; r++) {
            StringBuilder sb = new StringBuilder();
            for (int c = 0; c < cols; c++) {
                if (c > 0) {
                    sb.append(" ");
                }
                sb.append(String.format(fmt, cell.get(c, r)));
            }
            IO.println(sb.toString());
        }
    }

    private void printList(ArrayList<?> list) {
        if (list.isEmpty()) {
            IO.println("(none)");
            return;
        }
        for (Object o : list) {
            IO.println(o.toString());
        }
    }

    private static boolean inRange(int i, int size) {
        return i >= 0 && i < size;
    }

    @FunctionalInterface
    private interface TileCell {
        String get(int col, int row);
    }
}

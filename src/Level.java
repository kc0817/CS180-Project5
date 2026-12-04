package src;

public class Level {
    private int[][][] board;
    private int[] start;
    private int[] end;

    public Level(int[][][] board, int[] start, int[] end) {
        this.board = board;
        this.start = start;
        this.end = end;
    }
    
    public int[] getStart() {
        return start;
    }
    public int[] getEnd() {
        return end;
    }
    public int get(int x, int y, int z) {
        if (x < 0 || x >= board.length
            || y < 0 || y >= board[0].length
            || z < 0 || z >= board[0][0].length)
            throw new IllegalArgumentException("coordinates out of range of board: " + x + ", " + y + ", " + z + ", with dimensions: " + getXDim() + ", " + getYDim() + ", " + getZDim());
        return board[x][y][z];
    }
    public void set(int x, int y, int z, int tile) {
        if (x < 0 || x >= board.length
            || y < 0 || y >= board[0].length
            || z < 0 || z >= board[0][0].length)
            throw new IllegalArgumentException("coordinates out of range of board: " + x + ", " + y + ", " + z + ", with dimensions: " + getXDim() + ", " + getYDim() + ", " + getZDim());
        board[x][y][z] = tile;
    }

    public int getXDim() {
        return board.length;
    }
    public int getYDim() {
        return board[0].length;
    }
    public int getZDim() {
        return board[0][0].length;
    }
    public int tileAt(int x, int y, int z) {
        if (x < 0 || x >= board.length
            || y < 0 || y >= board[0].length
            || z < 0 || z >= board[0][0].length)
            throw new IllegalArgumentException("coordinates out of range of board: " + x + ", " + y + ", " + z + ", with dimensions: " + getXDim() + ", " + getYDim() + ", " + getZDim());
        return board[x][y][z];
    }

    // Prints the board one z-level at a time, each rendered as rows of y by x.
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (int z = 0; z < getZDim(); z++) {
            sb.append("z = ").append(z).append(":\n");
            for (int y = 0; y < getYDim(); y++) {
                for (int x = 0; x < getXDim(); x++) {
                    sb.append(board[x][y][z]);
                    if (x < getXDim() - 1) {
                        sb.append(" ");
                    }
                }
                sb.append("\n");
            }
        }
        return sb.toString();
    }
}
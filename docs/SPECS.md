create a new GamePanel class that overides JPanel. it should override the paintComponent funciton and not draw anythign yet. 
in Main.java code a createGUI fucntion that intiializes a JFrame and adds an empty GamePanel
the frame should default exit on close for the close operation, the size should be 800 x 800.
the createGUI functino should run on the EDT with the invoke later function by SwingUtilities. and the invoke later should be called in the main function.
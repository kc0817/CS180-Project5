Kevin Chen

Added extra feature: (one sentence)
The ability to push rocks and ramps around to progress further in the game. 
This is the right size, because it implies that I need some type of dynamic collision detection and collision resolution (I am aiming for grid based). I expect it to change play because I want to design levels that require the player to push ramps around in order to progress higher in the map, to push boulders in holes or to use goat charges to break blocks as a method of reaching new areas. The tests would check collision edge cases of when a player is in contact with a pushable object, they would check when a player can/cannot push blocks, they would check that pushed blocks are correctly updated in the game map, and that goats break only blocks that are breakable. 

Decomposition:
1. Isometric rendering of grid tiles and player sprites
- Oracle: eyes
2. Order objects based on back to front, bottom to top rendering order
- Oracle: eyes
2. Keyboard input for player movement
- Oracle: run
3. World scrolling (the camera doesn't see the whole map, it moves around to reveal new tiles)
Oracle: test + run
4. Collision detection between player and inanimate objects
Oracle: test + run
5. Implement goal tiles and level transitions
Oracle: run + test
6. Title screen, status bar
Oracle: eyes + run
7. Restarting + level skipping
Oracle: eyes + run
8. Twist 1: breakable objects
Oracle: test + run
9. Add in goat enemy
Oracle: test + run
10. Twist 2: Pushable objects
Oracle: test + run
11. Add in vines enemy
Oracle: test + run
12. Add coins
Oracle: test + run
12. Level design
Oracle: eyes + run

<!-- Tour:
1. Two kinds of opponents: 
- Goats: You will first see goats on the second level
- Vines: You will first see vines on the third level
2. Three things in the world: 
- Elevated ground tiles act as walls that the player cannot climb
- Coins add to your score and are incentives to explore new areas
- Ramps act as methods to climb to a new grid height to progress the level
3. Three stages: There are 5 levels, and you can press n to go backwards a level and m to go forwards
4. Animation: player has idle and walk animations, and both the goat and vine enemies have animations when they move around
5. Twists: breakable and pushable objects -->

Prompt entries (6-8 total for most important prompts): 
Prompt Entry 1:
1. i just created a Game.java. I want you to fill out readLevels as such: readLevels should look through each file in the levels folder, and for each file, create a new Level and add it tothe levels array. for each level.txt you should parse it as such: the first 3 numbers on teh first line will always be the x, y, z grid dimensions respectively of that level. then the next block fo lines that do not contain an empty line will be the lowest z level of the grid. then, the next blcok of lines that do not contain empty lines will be the second lowest z level fo the grid. you should fill out tye board of each level in this way accordingly.
2. I want you to change the error handling you did in Game to let the exceptions stop the program. if one of the level text files are defined wrong, i want to stop th8e program. or if a file doens't exist, stop the program.don't catch teh exceptoin and allow the program to keep running

Result:
- the agent's first changes assumed that the line where the txt specifies the x, y, z dimensions of the grid would not necessarily be the first line, adding ~20 lines of overhead code that I deleted. Later in the file if there were empty lines, it assumed that I wanted an empty grid layer when I meant that empty lines are just there for formatting reasons (so I rewrote this code).
- in teh model's second changes, it saw my changes but still didn't understand that empty lines are just for formatting and it still thinks that they mean empty grid layers. but it did implement the exception handling correctly

Verified by: passing in correctly formatted and incorrectly formated level.txt files 
Went wrong: If I gave the agent a correct level.txt file as reference it wouldn't have misunderstood me

Prompt Entry 2:
1. (Summarized): I asked the model to read the helper functios I made in Game and GamePanel to convert grid coordinates into isometric coordinates, to ge the current level, and to get the spritesheet location of a certain tile. Then I asked it to fill out the paintComponent function in GamePanel by loooping over the board in the current level, matching each tile code with its corresponding spritesheet locatino, athen creating an image from that and then drawing that image on to JPanel using the 10 parameter drawImage function in Graphics. Also, this time I asked if it had any questions because I had a theory that last time, the model wasn't confident abou the implementation but just didn't raise any concerns.
2. The model then asked me a question about the image drawing. It said that JPanel defines +y as downwards and wanted to confirm that to then draw an image upright, the top y of the image should be the bottom y - 32. also it automatically recognized 2 compile errors that I missed when I was making the helper functions and asked to correct them. then it gave me 3 preloaded answers, and I picked the one that confirmed its question and allowed it to fix the compile errors.
Result: Because my prompt was very specific, the model achieved what I asked for. However, a downside of this specificity is that there ended up still being other parts of the program that were unfinished that blocked the rendering from actually working. For example, the model didn't implement any z-ordering (which is good, I just think this is an interesting thing to note).

Verified by: eyes
Went wrong: nothing

Prompt Entry 3:
1. change the Player move functino so that when dx = +-1 and dy = 0, the player actually moves horizontal when drawing it to the gamepanel (when dx = 0 and dy = +-1, player should move vertically). to do this you need to like invert the isometric conversion. and when both dx and dy are non zero, then the player should mvoe along the grid lines. make sense? YOU SHOULD ONLY CHANGE PLAYER.JAVA

2. the diagonal case doesn't work. you shouldn't chnage botht he x and y because both of them are nonzero. when both dx and dy are pressed you should only be changing x or y

Result: after the first propmt, the model correctly implemented the movement if w/s or a/d was pressed, but incorrectly if both horizontal and vertical movement was requested. I thought that I specified the error enough in the second prompt, but apparently not because the second output didn't work either. So I ended up writing the code myself because it would have taken another few minutes to repropmt and get changes back, when I could have just made this change myself in a few minutes.

Verified by: test + eyes
Went wrong: I learned that I should only prompt the model for bigger, tasks, not miscellaneous items like this because it's just not time effective.

Prompt Entry 4:
1. Currently i just refactored the Tile record to take in a hitbox. but the collision handling in moveAndCollide don't account for the hitbox of each tile. can you refactor moveAndCollide so it takes into account each tiles hitbox? IF YOU HAVE ANY QUESTIONS PELASE ASK

2. great. can you now modify the moveAndCollide function again so that when a player runs into a pushable block, the player actualy pushes the block? when teh player is pushing the block you should scale the player movement by pushSlowdownScale. also, when the center of a block's hitbox get's pushed toa  new grid indice, you should update the level map accordingly using the set function in Level.java. and i don't know if you need to add extra code to account for this, but remember that pushable blocks can exist in 4 grid tiles at once.

Agent question: Confirming the design before I implement. Defaults: (1) pushable blocks tracked in a separate live list (continuous position); board cell updated to floor(center) via Level.set when the center crosses into a new cell. (2) Pushing only in the X/Y grid axes, on the block's own z-plane. (3) If a pushed block can't move because it hits an immovable tile, the board edge, or another block, the player stops as if it were a wall (no slowdown applied). Please flag anything you want different, or pick 'Use these defaults'.

3. yes you should use these defaults. the live list should hold objects of type Pushable (a new class I just created). you should finish the implementation of Pushable as well.

Result: the first prompt successfully refactored the collision logic, and after testing different hitboxes, I deemed it successful. So then I asked the agent to continue adding to the collision logic to implement pushing behavior. What surprised me was how specific the questions it asked me was. And everything it mentioned was like how I envisioned it, so I just agreed with it, and to try and ensure that it wouldn't go off track, I started writing a Pushable.java class to store the pushable objects in an arraylist. 

Verified: test + eyes
Went wrong: It took the model 40 minutes to output a solution. It gave me logically working code on the first try, but it took really long. And the code wasn't perfect, because visually, when the player pushed blocks around, the block updated in a blocky manner. Before, I said that I shouldn't give a model small tasks because it's a waste of time. From this, I think that I also cannot give the model a task too large because it will also be a waste of time. 


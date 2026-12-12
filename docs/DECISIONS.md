Kevin Chen

Added extra feature: (one sentence)
The ability to push crates around to progress further in the game. 
This is the right size, because it implies that I need modular collision handling infrastructure that allows me to implement custom collisions for this block while keeping previous collision logic and still allowing me to implement custom logic for different tiles (like ramps) later in the game. I expect it to change play because I want to design levels that require the player to push blocks around to push crates in holes to progress through the map, to use them to collect coins, and to use them to squish enemies. The tests would check collision edge cases of when a player is in contact with a pushable object, they would check when a player can/cannot push blocks, they would check that pushed blocks are correctly updated in the game map, and that they correctly squish enemies. 

Decomposition:
1. Isometric rendering of grid tiles and player sprites
- Oracle: eyes
2. Order objects based on back to front, bottom to top rendering order
- Oracle: eyes
3. Keyboard input for player movement
- Oracle: run
4. World scrolling (the camera doesn't see the whole map, it moves around to reveal new tiles)
Oracle: test + run
5. Collision detection between player and inanimate objects
Oracle: test + run
6. Add climbable ramps that allow the player to ascend to a new part of the level
Oracle: test + run
7. Add apples
Oracle: test + run
8. Twist: Pushable crates that change the grid level
Oracle: test + run
9. Add chaining feature for pushable crates so that player can push multiple at a time
Oracle: test + run
10. Add gravity checks for pushable blocks so they can fall, and apple checks so they can be used to collect apples
Oracle: test + run
11. Implement goal tiles and level transitions
Oracle: run + test
12. Title screen, status bar
Oracle: eyes + run
13. Restarting + level skipping
Oracle: eyes + run
14. Add in boar enemy
Oracle: test + run
15. Add wolf enemy
Oracle: test + run
16. Level design
Oracle: eyes + run
17. Polish title screen
Oracle: eyes
18. Message dialog boxes to talk to player
Oracle: eyes+run
19. find/make the art and animations for the game
Oracle: eyes

Tour:
1. Two kinds of opponents: 
Wolves: You will first see a wolf on the third level
- If you are on the same z as the wolves and if the wolf can pathfind to you, it will. The level will restart if you and the wolf go on the same cell.
- Boars: You will first see boars on the fourth level
- Boars patrol a constant path. But the level will also restart if you get hit by them.
2. Three things in the world: 
- Elevated ground tiles act as walls that the player cannot climb
- Apples add to your score and are incentives to explore new areas
- Ramps act as methods to climb to a new grid height to progress the level
3. Three stages: There are >=3 levels, and you can use the home button and the level interface in the home page to navigate between levels.
4. Animation: player has idle and walk animations, and both the boar and wolves and their own idle and walk animations.
5. Twists: pushable crates (these are the red boxes you see on level 1 and 2)

Prompt entries (6-8 total for most important prompts): 
Prompt Entry 1:
1. i just created a Game.java. I want you to fill out readLevels as such: readLevels should look through each file in the levels folder, and for each file, create a new Level and add it tothe levels array. for each level.txt you should parse it as such: the first 3 numbers on teh first line will always be the x, y, z grid dimensions respectively of that level. then the next block fo lines that do not contain an empty line will be the lowest z level of the grid. then, the next blcok of lines that do not contain empty lines will be the second lowest z level fo the grid. you should fill out tye board of each level in this way accordingly.
2. I want you to change the error handling you did in Game to let the exceptions stop the program. if one of the level text files are defined wrong, i want to stop th8e program. or if a file doens't exist, stop the program.don't catch teh exceptoin and allow the program to keep running

Result:
- the agent's first changes assumed that the line where the txt specifies the x, y, z dimensions of the grid would not necessarily be the first line, adding ~20 lines of overhead code that I REJECTED. It also wrote code where if there were empty lines, it assumed that I wanted an empty grid layer when I meant that empty lines are just there for formatting reasons (so I rewrote this code).
- in teh model's second changes, it saw my changes but still didn't understand that empty lines are just for formatting and it still thinks that they mean empty grid layers. but it did implement the exception handling correctly

Verified by: passing in correctly formatted and incorrectly formated level.txt files 
Went wrong: misunderstood how I wanted the txt file to be parsed

Prompt Entry 2:
1. (Summarized): I asked the model to read the helper functios I made in Game and GamePanel to convert grid coordinates into isometric coordinates, to ge the current level, and to get the spritesheet location of a certain tile. Then I asked it to fill out the paintComponent function in GamePanel by loooping over the board in the current level, matching each tile code with its corresponding spritesheet locatino, athen creating an image from that and then drawing that image on to JPanel using the 10 parameter drawImage function in Graphics. Also, this time I asked if it had any questions because I had a theory that last time, the model wasn't confident abou the implementation but just didn't raise any concerns.
2. The model then asked me a question about the image drawing. It said that JPanel defines +y as downwards and wanted to confirm that to then draw an image upright, the top y of the image should be the bottom y - 32. also it automatically recognized 2 compile errors that I missed when I was making the helper functions and asked to correct them. then it gave me 3 preloaded answers, and I picked the one that confirmed its question and allowed it to fix the compile errors.
Result: Because my prompt was very specific, the model achieved what I asked for. However, a downside of this specificity is that there ended up still being other parts of the program that were unfinished that blocked the rendering from actually working. For example, the model didn't implement any z-ordering (which is good, I just think this is an interesting thing to note).

Verified by: eyes
Went wrong: nothing

Prompt Entry 3:
1. change the Player move functino so that when dx = +-1 and dy = 0, the player actually moves horizontal when drawing it to the gamepanel (when dx = 0 and dy = +-1, player should move vertically). to do this you need to like invert the isometric conversion. and when both dx and dy are non zero, then the player should mvoe along the grid lines. make sense? 
- I rejected the first changes it proposed because it was also changing Game.java

2. YOU SHOULD ONLY CHANGE PLAYER.JAVA

3. the diagonal case doesn't work. you shouldn't chnage botht he x and y because both of them are nonzero. when both dx and dy are pressed you should only be changing x or y

Result: I stopped the first prompt early on when it requested to change the Game file. after the second propmt, the model correctly implemented the movement if w/s or a/d was pressed, but incorrectly if both horizontal and vertical movement was requested. I thought that I specified the error enough in the third prompt, but apparently not because the third output didn't work either. So I ended up writing the code myself because it would have taken another few minutes to repropmt and get changes back, when I could have just made this change myself in a few minutes.

Verified by: test + eyes
Went wrong: Task was too big and prompt was too vague relative to the scope of the task. Ended up wasting time

Prompt Entry 4:
1. Currently i just refactored the Tile record to take in a hitbox. but the collision handling in moveAndCollide don't account for the hitbox of each tile. can you refactor moveAndCollide so it takes into account each tiles hitbox? IF YOU HAVE ANY QUESTIONS PELASE ASK

2. great. can you now modify the moveAndCollide function again so that when a player runs into a pushable block, the player actualy pushes the block? when teh player is pushing the block you should scale the player movement by pushSlowdownScale. also, when the center of a block's hitbox get's pushed toa  new grid indice, you should update the level map accordingly using the set function in Level.java. and i don't know if you need to add extra code to account for this, but remember that pushable blocks can exist in 4 grid tiles at once.

Agent question: Confirming the design before I implement. Defaults: (1) pushable blocks tracked in a separate live list (continuous position); board cell updated to floor(center) via Level.set when the center crosses into a new cell. (2) Pushing only in the X/Y grid axes, on the block's own z-plane. (3) If a pushed block can't move because it hits an immovable tile, the board edge, or another block, the player stops as if it were a wall (no slowdown applied). Please flag anything you want different, or pick 'Use these defaults'.

3. yes you should use these defaults. the live list should hold objects of type Pushable (a new class I just created). you should finish the implementation of Pushable as well.

Result: the first prompt successfully refactored the collision logic, and after testing different hitboxes, I deemed it successful. So then I asked the agent to continue adding to the collision logic to implement pushing behavior. What surprised me was how specific the questions it asked me was. And everything it mentioned was like how I envisioned it, so I just agreed with it, and to try and ensure that it wouldn't go off track, I started writing a Pushable.java class to store the pushable objects in an arraylist. 

Verified: test + eyes
Went wrong: It took the model 40 minutes to output a solution. It gave me logically working code on the first try, but it took really long. And the code wasn't perfect, because visually, when the player pushed blocks around, the block updated in a blocky manner. Before, I said that I shouldn't give a model small tasks because it's a waste of time. From this, I think that I also cannot give the model a task too large because it will also be a waste of time. 

Prompt Entry 5:
1. I want you to change the player movement so that the player can only move along the grid lines.
- it spent like 5 minutes reading different files. I accepted these reads because I thought that maybe it wanted more context, but then it asked to read my level1.txt file (which there is zero need for it to read)
2. So then I reprompted: "BRO THERE IS NO NEED. JUST CHANGE THE FRICKING PLAYER.JAVA STEP FUNCTION AND CHANGE THE INPUT LISTENERS SO THAT ONLY DX OR DY CAN BE 0 AT A TIME"
- After this, it immediately implemented the change. 

3. Then, because it already had context of the player movement refactor, I thought it would be easier to just implement another movement change in the same task, so I prompted: ok, now can you change the player movement so that the player can only exist at the center of a tile? essentially, i want you to refactor the player so that its x y and z are ints. but while the user is holding down a movement key, the player should lerp between one tile and the next. when the user releases, the player should finish the lerp so that visually, it ends centered on a tile again. you do NOT need to worry about modifying how the player is drawn; i will handle that. you should just modify how the players coordinates are stored. ANY QUESTIONS???
- Then it asked me what to do with the currently existing collision logic, because changing the player movement would break it and cause syntax errors. I said that to ignore it completely and I would deal with it later. 

3. Then I prompted: ok now i want you to change Game.java so that collisions work as such:
if a player tries to move into a grid spot with an immovable tile, the playuer should just not move. if the player tries to move into a grid spot with a pushable tile, the pushable tille's grid indice should immediately update, BUT visually the pushable tile should also lerp so that it gives the illusion that the player is pushing the tile. you should store the lerp data for the pushable tile while it is lerping int eh Pushable class. you should modify the pushable class so it only contains what is necessary for this logic. and you should keep the arraylist structure to store all the pushables. ANY QUESTIONS?
- Then it asked how the collision checks and player movements should be tied together, to which I responded that whenever the dx or dy inputs from Input.java are nonzero, you should check fi the player can start a new movement lerp. If so, then you should check if the player would collide into an immovable object or not, or if it's pushing something that would collide into an immovable object. if not, perform the movement. 
- Then, while reviewing one of the diffs for Tile.java I saw a bug in the getter functions for the render coordinates, so I asked the model about it (because I was unsure if it was actually a bug). The model confirmed the bug and fixed it. 

4. I tested it and saw that everything worked except the visual rendering of block pushing and pushing multiple blocks. The block was sharply moving from indice to indice, and wasn't lerping. I realized that the model forgot to udpate the paintComponent function to render PUSHABLE tiles differently, so I just implemented it myself. (Same for pushing multiple blocks. the model just forgot about this case so I slightly altered its push algorithm for one block)

Went wrong: nothing really went wrong here. I think I broke up the chunks into manageable sizes, and I was more specific on the implementation plan than my previous prompting attemps, so the model had to do less thinking, and responded relatively quickly. 

Prompt Entry 5:
1. ok i want you to do  BIG REFACTOR. right now, my level grid stores tile codes, and when ever i want to access something i need to refere tot he correspondoing tile. but this is not scalable. becuase if i ever want anything custom for a tile, i will need to add extra infrastructure. so i want you to rfactor the level grid so that instead of storing tile codes, it stores Tile objects. and basically, Tile shoudl nwo be an abstract class. and every type of tile should extend that class. and when iterating over the grid to draw it, you should get the tile type, cast the tile to the appropriate type, and then call the tile's draw function. this is a REALLY BIG CHANGE. so please ask me questions because i am sure that i have not specified how to implement a lot of important info
- Zoo asked: Which overall refactor model do you want? (This is the central decision — it determines whether the risky push/deferred/coin logic moves into Tile or stays in Game's manager lists.)

2. i want to do a full merge. but befor eyou start, i have some quetions on your implementation.im confused on how you could possible move the logic of pushing into the pushable tie, because during a push the player speed is also dampened. and in general, for tiles that create effects that are not self contained to that tile, how will you implement these functionalities?
- Zoo responds: Premise check: nothing is actually dampening the player today. I grepped every use of speed/dampen. There is no "tile reads dampened player speed" case to preserve--if anything you may want to add dampening later. the governing rule: State and animation intrinsic to one cell lives in that Tile. Logic that spans multiple entities(player + several blocks + the boardd) is an algorithm that stays in the Game orchestrator--which passes the needed context in as arguments and lets tiles request world changes out through that context. Do you agree with this ownership split? Tile owns: its grid cell, its own animation/lerp/deferred/effect state, and draw/update. Game owns: neighbor-scan push-chain algorithm, atomic board rewrite, gravity/hop input pipeline, and world rules (score, win). Cross-tile effects go through a GameContext handle passed into tile.update/draw/onEnter (tiles request, Game applies), plus an optional small capability interface (e.g. MovementModifier / onEnter) for rules Game must sequence.

3. yes i agree with the split. and don't add teh plahgyer speed dmapen when the playher pushes a block; this was an old feature that i misremembered. you can star the impleemntation now

Zoo started its implementation, but I REJECTED it halfway:
4. wait i don't know fiyou were planning this but in te abstract tile function can you createa canEnter and enter() functions? i want you to give your opinino, but i feel like these functions will add a LOT of flexibility in the tile functionality. for coins, you can add all the effect stuff in enter(). for immovables, you can just set canEtner to false, and for pushables you can set canEtner to be wheter there is room to push and on the enter you pusht eh block. etc. what do you think?

Zoo responds: My opinion: yes, do it — it's the keystone of the whole refactor...and a bunch of fluff that basically repeats its yes
- It asks: The only open decision is coin timing: coins currently trigger ON REST (Game.collectCoins) and must also fire when the player FALLS onto them (gravity doesn't go through the hop path). How do you want enter() modeled for that?

5. Two hooks: canEnter(ctx,dir)+enter(ctx,dir) fire at move-start for gating & move-initiation effects (wall/push/climb), PLUS an onArrive(ctx) that fires whenever the player comes to REST on a tile (from a hop OR a fall). Coins go in onArrive. Cleanest & most correct for gravity-drops; slightly more surface area.
- Then it implemented the code and verified that everything still compiled. 

Result: the refactor worked. Every feature still worked exactly the same, and the agent verified this by running commands in its own sandbox terminal. 
Went wrong: although the refactor worked, the code still wasn't as abstracted as I wanted it to be. So I went back and rewrote some code to clean up the logic in the Game.java update function

Prompt Entry 6:
1. In the title screen, move the buttons up so that they aren't on the complete bottom. remove the play button, and enlarge the size of each button. and increase the height of each button, so that below you can put 3 apples. if the player has collected all 3 apples, they should be drawn with full opacity. for each apple that the player hasn't collected, draw it (starting from the rightmost apple) with 50% opacity. make sense?
- Zoo doesn't ask any questions and implements the change. The apple visual work (they initially start at 50% opacity and they fill in for each apple collected), but it crops the apple sprite.

2. Can you draw an extra 2 pixels of height (before scaling the apple) for the apple sprites on the home page? currently the bottoms are cut off. Also, change the apple visuals on the home page so that you only update them when the player successfully finishes a level. For example, if on level 1, the player collects all 3 apples but dies, when they return to the home page, none of hte apples should be lit up for level 1.
- Success; there was nothing wrong with this prompt (it just took a long time)

3. When drawing the apple icon in the status label on the screen, offset its y by -5 pixels. also since there are 5 levels, make it so that the buttons on the home screen are organized in a gridlayout. so the 5th level button should appear below the 1st. and right now the 5th level button is too close to the bottom. give more spacing there
- had to tweak some of the spacing manually afterwards

Result: these prompts were pretty successful, they were just slow. (Not much I can do about that though). However, I learned that I can't expect ZooCode to successfully oneshot UI changes, since it can't actually see the GUI. 
Went wrong: nothing


Art credits:
I got the pixel font from: https://yukipixels.itch.io/boldpixels
I got the flower particle effect from: https://magicpixel.art/particles
Most of the tileset and all of the critter art came from: https://scrabling.itch.io/pixel-isometric-tiles
The rest of the tileset I made by hand
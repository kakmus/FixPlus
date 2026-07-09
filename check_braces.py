with open("app/src/main/java/com/example/ui/MainLayout.kt", "r") as f:
    lines = f.readlines()

stack = []
for i, line in enumerate(lines):
    for char in line:
        if char == '{':
            stack.append((i + 1, line.strip()))
        elif char == '}':
            if len(stack) == 0:
                print(f"Extra closing brace at line {i + 1}: {line.strip()}")
            else:
                stack.pop()

print("Checking finished.")
if len(stack) > 0:
    print(f"Total unclosed braces: {len(stack)}")
    print("Unclosed braces at the end:")
    for i, line in stack[-10:]:
        print(f"Line {i}: {line}")
else:
    print("All braces are matched!")

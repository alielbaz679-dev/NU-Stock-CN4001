using System;
using System.ComponentModel;
using System.Runtime.InteropServices;
using System.Text;
using Microsoft.Win32.SafeHandles;

// The Java application requests each line over a private pipe. This process
// owns every keyboard read, so no other buffered reader can swallow a line.
internal static class ConsoleInput
{
    private const int CapsLockOn = 0x0080;
    private const int KeyEvent = 1;
    private const int VirtualCapsLock = 0x14;

    [StructLayout(LayoutKind.Explicit, Size = 20)]
    private struct InputRecord
    {
        [FieldOffset(0)] public short Type;
        [FieldOffset(4)] public int KeyDown;
        [FieldOffset(8)] public ushort RepeatCount;
        [FieldOffset(10)] public ushort VirtualKey;
        [FieldOffset(14)] public ushort Unicode;
        [FieldOffset(16)] public uint ControlState;
    }

    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern SafeFileHandle CreateFile(string name, uint access, uint share,
        IntPtr security, uint creation, uint flags, IntPtr template);

    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern bool ReadConsoleInput(SafeFileHandle input, out InputRecord record,
        uint length, out uint read);

    [DllImport("user32.dll")]
    private static extern short GetKeyState(int key);

    [StructLayout(LayoutKind.Sequential)]
    private struct Point { public short X, Y; }

    [StructLayout(LayoutKind.Sequential)]
    private struct ScreenInfo
    {
        public Point Size, Cursor;
        public ushort Attributes;
        public short Left, Top, Right, Bottom;
        public Point Maximum;
    }

    [DllImport("kernel32.dll")]
    private static extern IntPtr GetStdHandle(int number);
    [DllImport("kernel32.dll")]
    private static extern bool GetConsoleScreenBufferInfo(IntPtr output, out ScreenInfo info);
    [DllImport("kernel32.dll")]
    private static extern bool SetConsoleCursorPosition(IntPtr output, Point position);

    private static void MoveBack(int cells)
    {
        if (cells == 0) return;
        IntPtr output = GetStdHandle(-12); // Standard error is the visible console.
        ScreenInfo info;
        if (!GetConsoleScreenBufferInfo(output, out info)) throw new Win32Exception();
        int offset = Math.Max(0, info.Cursor.Y * info.Size.X + info.Cursor.X - cells);
        Point position = new Point { X = (short)(offset % info.Size.X), Y = (short)(offset / info.Size.X) };
        if (!SetConsoleCursorPosition(output, position)) throw new Win32Exception();
    }

    private static string ReadLine(SafeFileHandle input, bool secret)
    {
        var text = new StringBuilder();
        bool capsLock = (GetKeyState(VirtualCapsLock) & 1) != 0;
        const string warning = "[Caps Lock is ON] ";
        if (secret && capsLock) Console.Error.Write(warning);

        while (true)
        {
            InputRecord record;
            uint count;
            if (!ReadConsoleInput(input, out record, 1, out count))
                throw new Win32Exception(Marshal.GetLastWin32Error());
            if (count == 0 || record.Type != KeyEvent) continue;

            bool capsNow = (record.ControlState & CapsLockOn) != 0;
            if (secret && capsNow != capsLock)
            {
                MoveBack(text.Length + (capsLock ? warning.Length : 0));
                if (capsNow) Console.Error.Write(warning);
                Console.Error.Write(new string('*', text.Length));
                if (!capsNow)
                {
                    Console.Error.Write(new string(' ', warning.Length));
                    MoveBack(warning.Length);
                }
            }
            capsLock = capsNow;
            if (record.KeyDown == 0) continue;

            char character = (char)record.Unicode;
            if (record.VirtualKey == 13 || character == '\r' || character == '\n')
            {
                Console.Error.WriteLine();
                string result = text.ToString();
                for (int i = 0; i < text.Length; i++) text[i] = '\0';
                return result;
            }
            if (character == 26 && text.Length == 0)
            {
                Console.Error.WriteLine();
                return null;
            }

            int repeats = Math.Max(1, (int)record.RepeatCount);
            for (int i = 0; i < repeats; i++)
            {
                if (character == '\b' && text.Length > 0)
                {
                    int removed = char.IsLowSurrogate(text[text.Length - 1]) &&
                        text.Length > 1 && char.IsHighSurrogate(text[text.Length - 2]) ? 2 : 1;
                    for (int j = 0; j < removed; j++)
                    {
                        text[text.Length - 1] = '\0';
                        text.Length--;
                        Console.Error.Write("\b \b");
                    }
                }
                else if (!char.IsControl(character) && text.Length < (secret ? 256 : 4096))
                {
                    text.Append(character);
                    Console.Error.Write(secret ? '*' : character);
                }
            }
        }
    }

    private static int Main()
    {
        try
        {
            using (var input = CreateFile("CONIN$", 0xC0000000, 3, IntPtr.Zero, 3, 0, IntPtr.Zero))
            {
                if (input.IsInvalid) return 1;
                Console.WriteLine("READY");
                string mode;
                while ((mode = Console.ReadLine()) != null)
                {
                    if (mode != "secret" && mode != "line") return 1;
                    string value = ReadLine(input, mode == "secret");
                    if (value == null) return 0;
                    byte[] encoded = Encoding.UTF8.GetBytes(value);
                    Console.WriteLine(Convert.ToBase64String(encoded));
                    Array.Clear(encoded, 0, encoded.Length);
                }
            }
            return 0;
        }
        catch (Win32Exception)
        {
            return 1;
        }
    }
}
